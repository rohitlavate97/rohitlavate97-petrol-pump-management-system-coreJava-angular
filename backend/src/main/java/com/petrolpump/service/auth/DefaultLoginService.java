package com.petrolpump.service.auth;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.dto.auth.LoginRequest;
import com.petrolpump.dto.auth.LoginResponse;
import com.petrolpump.entity.User;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.InvalidCredentialsException;
import com.petrolpump.mapper.UserMapper;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Password login.
 *
 * <h2>Not leaking information</h2>
 * <ul>
 *   <li>One error for every failure ({@link InvalidCredentialsException}); the real reason is audited.</li>
 *   <li>Comparable timing: for an unknown user the password is still checked - against a dummy
 *       hash of the same cost - so response time does not reveal which usernames exist.</li>
 *   <li>The password is verified even for locked or disabled accounts, for the same reason.</li>
 * </ul>
 *
 * <h2>Lock-out</h2>
 * Wrong passwords are counted atomically; reaching the threshold locks the account temporarily.
 * While locked, attempts are rejected without counting. A success resets the count.
 *
 * <h2>Hash upgrades</h2>
 * Login is the only moment the plain password is known: if the stored hash used a lower BCrypt
 * cost than configured, it is re-hashed and stored.
 */
public final class DefaultLoginService implements LoginService {

    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final JwtService jwtService;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final SecurityConfig config;
    private final Clock clock;
    private final String dummyHash;

    public DefaultLoginService(UserRepository users, PasswordHasher passwordHasher, JwtService jwtService,
                               TransactionOperations transactions, AuditLogger auditLogger, SecurityConfig config, Clock clock) {
        this.users = Objects.requireNonNull(users, "users");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.jwtService = Objects.requireNonNull(jwtService, "jwtService");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.config = Objects.requireNonNull(config, "config");
        this.clock = Objects.requireNonNull(clock, "clock");
        // Same cost as real hashes, so checking it takes the same time; its password is unguessable.
        this.dummyHash = passwordHasher.hash(UUID.randomUUID().toString());
    }

    @Override
    public LoginResponse login(LoginRequest request, RequestMetadata metadata) {
        String identifier = request.identifier().strip();
        boolean byEmail = identifier.contains("@");
        Optional<User> found = byEmail ? users.findByEmail(identifier) : users.findByUsername(identifier);
        String normalized = byEmail ? User.normalizeEmail(identifier) : User.normalizeUsername(identifier);

        if (found.isEmpty()) {
            passwordHasher.matches(request.password(), dummyHash);
            auditFailure(null, normalized, "UNKNOWN_USER", null, metadata);
            throw new InvalidCredentialsException();
        }
        User user = found.get();
        boolean passwordMatches = passwordHasher.matches(request.password(), user.passwordHash());
        Instant now = clock.instant();

        if (user.status() != UserStatus.ACTIVE) {
            auditFailure(user.id(), normalized, "ACCOUNT_" + user.status(), null, metadata);
            throw new InvalidCredentialsException();
        }
        if (user.isTemporarilyLocked(now)) {
            auditFailure(user.id(), normalized, "TEMPORARILY_LOCKED", user.lockedUntil(), metadata);
            throw new InvalidCredentialsException();
        }
        if (!passwordMatches) {
            transactions.runInTransaction(() -> {
                UserRepository.FailedLogin outcome = users.recordFailedLogin(user.id(), config.maxFailedLogins(),
                        now.plus(config.lockoutDuration()));
                auditFailure(user.id(), normalized, "BAD_PASSWORD", outcome.lockedUntil(), metadata);
            });
            throw new InvalidCredentialsException();
        }
        return succeed(user, request.password(), now, metadata);
    }

    private LoginResponse succeed(User user, String password, Instant now, RequestMetadata metadata) {
        // Hash outside the transaction (slow); only the writes happen inside.
        String upgradedHash = passwordHasher.needsRehash(user.passwordHash()) ? passwordHasher.hash(password) : null;
        transactions.runInTransaction(() -> {
            if (upgradedHash != null) {
                user.changePasswordHash(upgradedHash);
                users.save(user);
            }
            users.recordSuccessfulLogin(user.id(), now);
            auditLogger.record(new AuditEvent("LOGIN_SUCCEEDED", "User", user.id(), user.id(),
                    upgradedHash == null ? Map.of() : Map.of("bcryptCostUpgraded", true), metadata));
        });
        user.recordSuccessfulLogin(now);

        JwtService.IssuedToken token = jwtService.issue(new AuthenticatedUser(user.id(), user.username(), user.roles()));
        return new LoginResponse(token.value(), "Bearer", config.accessTokenTtl().toSeconds(), token.expiresAt(),
                UserMapper.toResponse(user));
    }

    private void auditFailure(Long userId, String identifier, String reason, Instant lockedUntil, RequestMetadata metadata) {
        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("identifier", identifier);
        changes.put("reason", reason);
        if (lockedUntil != null) {
            changes.put("lockedUntil", lockedUntil.toString());
        }
        auditLogger.record(new AuditEvent("LOGIN_FAILED", "User", userId, null, changes, metadata));
    }
}
