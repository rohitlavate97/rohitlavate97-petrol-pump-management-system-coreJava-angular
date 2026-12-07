package com.petrolpump.service.auth;

import com.petrolpump.config.PasswordResetConfig;
import com.petrolpump.dto.auth.ChangePasswordRequest;
import com.petrolpump.dto.auth.ResetPasswordRequest;
import com.petrolpump.entity.User;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.InvalidResetTokenException;
import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.repository.auth.PasswordResetTokenRepository;
import com.petrolpump.repository.auth.RefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.OpaqueTokens;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.validation.FieldError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Password change and the forgot/reset flow.
 *
 * <ul>
 *   <li>Every successful change or reset revokes <em>all</em> sessions: whoever knew the old
 *       password loses access everywhere.</li>
 *   <li>{@link #requestReset} never reveals whether an e-mail belongs to an account.</li>
 *   <li>Reset tokens are checked first and consumed last: a new password rejected by the policy
 *       does not burn the link; consumption itself is a single-use conditional UPDATE.</li>
 *   <li>Hashing (BCrypt, ~250 ms) happens before the short write transactions.</li>
 * </ul>
 */
public final class PasswordService {

    private static final Logger log = LoggerFactory.getLogger(PasswordService.class);

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordHasher passwordHasher;
    private final PasswordPolicy passwordPolicy;
    private final PasswordResetNotifier notifier;
    private final PasswordResetConfig config;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public PasswordService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordResetTokenRepository resetTokens,
                           PasswordHasher passwordHasher, PasswordPolicy passwordPolicy, PasswordResetNotifier notifier,
                           PasswordResetConfig config, TransactionOperations transactions, AuditLogger auditLogger, Clock clock) {
        this.users = Objects.requireNonNull(users, "users");
        this.refreshTokens = Objects.requireNonNull(refreshTokens, "refreshTokens");
        this.resetTokens = Objects.requireNonNull(resetTokens, "resetTokens");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.passwordPolicy = Objects.requireNonNull(passwordPolicy, "passwordPolicy");
        this.notifier = Objects.requireNonNull(notifier, "notifier");
        this.config = Objects.requireNonNull(config, "config");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Changes the caller's password and ends all their sessions.
     *
     * @throws ValidationException      (422) wrong current password, policy violation, or unchanged password
     * @throws UnauthenticatedException (401) if the account is no longer active
     */
    public void changePassword(AuthenticatedUser principal, ChangePasswordRequest request, RequestMetadata metadata) {
        User user = users.findById(principal.userId())
                .filter(found -> found.status() == UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthenticatedException("Account is no longer active"));
        if (!passwordHasher.matches(request.currentPassword(), user.passwordHash())) {
            auditLogger.record(new AuditEvent("PASSWORD_CHANGE_FAILED", "User", user.id(), user.id(),
                    Map.of("reason", "WRONG_CURRENT_PASSWORD"), metadata));
            throw invalid("currentPassword", "is incorrect");
        }
        checkPolicy(request.newPassword(), user);
        if (passwordHasher.matches(request.newPassword(), user.passwordHash())) {
            throw invalid("newPassword", "must differ from the current password");
        }
        String newHash = passwordHasher.hash(request.newPassword());
        Instant now = clock.instant();
        transactions.runInTransaction(() -> {
            user.changePasswordHash(newHash);
            users.save(user);
            int sessions = refreshTokens.revokeAllForUser(user.id(), now);
            resetTokens.invalidateForUser(user.id(), now);
            auditLogger.record(new AuditEvent("PASSWORD_CHANGED", "User", user.id(), user.id(),
                    Map.of("sessionsRevoked", sessions), metadata));
        });
    }

    /**
     * Starts a reset for an active account with this e-mail. Silently does nothing otherwise, so the
     * caller learns nothing about which e-mails are registered.
     */
    public void requestReset(String email, RequestMetadata metadata) {
        Optional<User> found = users.findByEmail(email).filter(user -> user.status() == UserStatus.ACTIVE);
        if (found.isEmpty()) {
            log.debug("Password reset requested for an e-mail without an active account");
            return;
        }
        User user = found.get();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(config.tokenTtl());
        String token = OpaqueTokens.generate();
        transactions.runInTransaction(() -> {
            // Only the newest link works.
            resetTokens.invalidateForUser(user.id(), now);
            resetTokens.insert(user.id(), OpaqueTokens.hash(token), expiresAt, now);
            auditLogger.record(new AuditEvent("PASSWORD_RESET_REQUESTED", "User", user.id(), null, Map.of(), metadata));
        });
        try {
            notifier.sendResetLink(user, config.linkFor(token), expiresAt);
        } catch (RuntimeException e) {
            // The response must look the same either way; operators see the failure in the log.
            log.error("Could not deliver a password reset link for user {}", user.id(), e);
        }
    }

    /**
     * Sets a new password using a reset token; clears any lock-out and ends all sessions.
     *
     * @throws InvalidResetTokenException (400) unknown, used or expired token, or inactive account
     * @throws ValidationException        (422) if the new password violates the policy
     */
    public void resetPassword(ResetPasswordRequest request, RequestMetadata metadata) {
        String tokenHash = OpaqueTokens.hash(request.token().strip());
        Instant now = clock.instant();
        long userId = resetTokens.findActiveUserId(tokenHash, now).orElseThrow(InvalidResetTokenException::new);
        User user = users.findById(userId)
                .filter(found -> found.status() == UserStatus.ACTIVE)
                .orElseThrow(InvalidResetTokenException::new);
        checkPolicy(request.newPassword(), user);
        String newHash = passwordHasher.hash(request.newPassword());

        transactions.runInTransaction(() -> {
            if (!resetTokens.consume(tokenHash, now)) {
                throw new InvalidResetTokenException();   // used concurrently since our check
            }
            user.changePasswordHash(newHash);
            user.clearLockout();
            users.save(user);
            int sessions = refreshTokens.revokeAllForUser(user.id(), now);
            resetTokens.invalidateForUser(user.id(), now);
            auditLogger.record(new AuditEvent("PASSWORD_RESET", "User", user.id(), user.id(),
                    Map.of("sessionsRevoked", sessions), metadata));
        });
    }

    private void checkPolicy(String newPassword, User user) {
        List<String> violations = passwordPolicy.check(newPassword, user.username(), user.email());
        if (!violations.isEmpty()) {
            throw invalid("newPassword", String.join("; ", violations));
        }
    }

    private static ValidationException invalid(String field, String message) {
        return new ValidationException(List.of(new FieldError(field, message, null)));
    }
}
