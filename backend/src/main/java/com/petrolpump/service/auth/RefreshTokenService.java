package com.petrolpump.service.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.entity.RefreshToken;
import com.petrolpump.entity.User;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.repository.auth.RefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.security.OpaqueTokens;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serial;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Refresh-token sessions: issue at login, rotate on every refresh, revoke on logout.
 *
 * <h2>Rotation with reuse detection</h2>
 * Each refresh consumes the presented token and issues a successor in the same <em>family</em>.
 * A token that was already rotated must never come back: if it does, two parties hold copies
 * (the user and a thief), and there is no telling which is which - so the whole family is revoked
 * and both must log in again. Single use is enforced by a conditional UPDATE in the database, so
 * even two simultaneous refreshes with the same token cannot both succeed.
 *
 * <p>Every failure is the same 401 for the client; the reason is audited.
 */
public final class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

    /** The client-held token and its expiry (for the cookie's Max-Age). */
    public record IssuedRefreshToken(String value, Instant expiresAt) {

        @Override
        public String toString() {
            return "IssuedRefreshToken[value=****, expiresAt=" + expiresAt + "]";
        }
    }

    /** A successful rotation: whose session it is, and the successor token. */
    public record Rotation(User user, IssuedRefreshToken refreshToken) {
    }

    /** Thrown inside the rotation transaction when another request consumed the token first. */
    private static final class LostRotationRace extends RuntimeException {
        @Serial
        private static final long serialVersionUID = 1L;

        /** No message, no stack trace: pure control flow, never logged or rethrown. */
        LostRotationRace() {
            super(null, null, false, false);
        }
    }

    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final RefreshTokenConfig config;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository tokens, UserRepository users, TransactionOperations transactions,
                               AuditLogger auditLogger, RefreshTokenConfig config, Clock clock) {
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.users = Objects.requireNonNull(users, "users");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.config = Objects.requireNonNull(config, "config");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Starts a new session (a new family) for a user who just logged in. */
    public IssuedRefreshToken issue(long userId, RequestMetadata metadata) {
        Instant now = clock.instant();
        String value = OpaqueTokens.generate();
        Instant expiresAt = now.plus(config.ttl());
        tokens.insert(newToken(userId, value, UUID.randomUUID(), expiresAt, metadata, now));
        return new IssuedRefreshToken(value, expiresAt);
    }

    /**
     * Consumes {@code presentedToken} and returns its successor.
     *
     * @throws UnauthenticatedException for a missing, unknown, revoked, expired or reused token, or
     *                                  an account that is no longer active
     */
    public Rotation rotate(String presentedToken, RequestMetadata metadata) {
        RefreshToken current = find(presentedToken).orElseThrow(RefreshTokenService::invalid);
        Instant now = clock.instant();

        if (current.isRevoked()) {
            if (current.wasRotated()) {
                reuseDetected(current, now, metadata);
            }
            throw invalid();
        }
        if (current.isExpired(now)) {
            throw invalid();
        }
        Optional<User> user = users.findById(current.userId()).filter(found -> found.status() == UserStatus.ACTIVE);
        if (user.isEmpty()) {
            // Disabled or deleted since login: end the session for good.
            tokens.revokeFamily(current.familyId(), now);
            throw invalid();
        }

        String value = OpaqueTokens.generate();
        Instant expiresAt = now.plus(config.ttl());
        RefreshTokenRepository.NewRefreshToken successor = newToken(current.userId(), value, current.familyId(),
                expiresAt, metadata, now);
        try {
            transactions.runInTransaction(() -> {
                if (tokens.rotate(current.id(), successor, now).isEmpty()) {
                    throw new LostRotationRace();
                }
                auditLogger.record(new AuditEvent("SESSION_REFRESHED", "User", current.userId(), current.userId(),
                        Map.of("family", current.familyId().toString()), metadata));
            });
            return new Rotation(user.get(), new IssuedRefreshToken(value, expiresAt));
        } catch (LostRotationRace e) {
            // The transaction rolled back; revoke the family afterwards so the revocation persists.
            reuseDetected(current, now, metadata);
            throw invalid();
        }
    }

    /** Ends the session the token belongs to. Idempotent: unknown or missing tokens are ignored. */
    public void logout(String presentedToken, RequestMetadata metadata) {
        find(presentedToken).ifPresent(token -> {
            int revoked = tokens.revokeFamily(token.familyId(), clock.instant());
            if (revoked > 0) {
                auditLogger.record(new AuditEvent("LOGOUT", "User", token.userId(), token.userId(),
                        Map.of("family", token.familyId().toString()), metadata));
            }
        });
    }

    private Optional<RefreshToken> find(String presentedToken) {
        if (presentedToken == null || presentedToken.isBlank()) {
            return Optional.empty();
        }
        return tokens.findByHash(OpaqueTokens.hash(presentedToken.strip()));
    }

    /** Only the hash of {@code value} is handed to the repository. */
    private static RefreshTokenRepository.NewRefreshToken newToken(long userId, String value, UUID familyId, Instant expiresAt,
                                                                  RequestMetadata metadata, Instant now) {
        return new RefreshTokenRepository.NewRefreshToken(userId, OpaqueTokens.hash(value), familyId, expiresAt,
                metadata.userAgent(), metadata.ipAddress(), now);
    }

    private void reuseDetected(RefreshToken token, Instant now, RequestMetadata metadata) {
        int revoked = tokens.revokeFamily(token.familyId(), now);
        log.warn("Refresh token reuse for user {} (family {}): {} active token(s) revoked",
                token.userId(), token.familyId(), revoked);
        auditLogger.record(new AuditEvent("REFRESH_TOKEN_REUSE", "User", token.userId(), null,
                Map.of("family", token.familyId().toString(), "revoked", revoked), metadata));
    }

    private static UnauthenticatedException invalid() {
        return new UnauthenticatedException("Invalid or expired session; please log in again");
    }
}
