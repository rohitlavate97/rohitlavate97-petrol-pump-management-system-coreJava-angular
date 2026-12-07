package com.petrolpump.service.auth;

import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.mapper.UserMapper;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;

import java.util.Map;
import java.util.Objects;

/**
 * Registers CUSTOMER accounts.
 *
 * <ol>
 *   <li>Pre-check username and e-mail for a clear 409 in the common case.</li>
 *   <li>Hash the password <em>before</em> opening the transaction: BCrypt takes ~250 ms, and doing
 *       it inside would hold a pooled connection idle for that long.</li>
 *   <li>In one transaction: insert user and role, write the audit row.</li>
 *   <li>Two concurrent registrations can both pass the pre-check; the database's unique index then
 *       rejects the second insert, which is translated to the same 409. The pre-check is for user
 *       experience; the index is what guarantees uniqueness.</li>
 * </ol>
 */
public final class DefaultRegistrationService implements RegistrationService {

    static final String USERNAME_CONSTRAINT = "users_username_key";
    static final String EMAIL_CONSTRAINT = "users_email_key";

    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;

    public DefaultRegistrationService(UserRepository users, PasswordHasher passwordHasher,
                                      TransactionOperations transactions, AuditLogger auditLogger) {
        this.users = Objects.requireNonNull(users, "users");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
    }

    @Override
    public UserResponse register(RegisterRequest request, RequestMetadata metadata) {
        String username = User.normalizeUsername(request.username());
        String email = User.normalizeEmail(request.email());
        if (users.existsByUsername(username)) {
            throw usernameTaken(username);
        }
        if (users.existsByEmail(email)) {
            throw emailTaken(email);
        }

        User user = new User(username, email, passwordHasher.hash(request.password()), request.fullName());
        user.changePhone(request.phone());
        user.grant(RoleCode.CUSTOMER);

        try {
            User saved = transactions.inTransaction(() -> {
                User created = users.save(user);
                auditLogger.record(new AuditEvent("USER_REGISTERED", "User", created.id(), null,
                        Map.of("username", created.username(), "roles", RoleCode.CUSTOMER.name()), metadata));
                return created;
            });
            return UserMapper.toResponse(saved);
        } catch (DataIntegrityViolationException e) {
            // The race: another registration took the name between our check and our insert.
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE && USERNAME_CONSTRAINT.equals(e.constraint())) {
                throw usernameTaken(username);
            }
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE && EMAIL_CONSTRAINT.equals(e.constraint())) {
                throw emailTaken(email);
            }
            throw e;
        }
    }

    private static DuplicateResourceException usernameTaken(String username) {
        return new DuplicateResourceException("User", "username", username);
    }

    private static DuplicateResourceException emailTaken(String email) {
        return new DuplicateResourceException("User", "email", email);
    }
}
