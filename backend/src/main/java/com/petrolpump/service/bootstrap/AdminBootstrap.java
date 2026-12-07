package com.petrolpump.service.bootstrap;

import com.petrolpump.config.BootstrapAdminConfig;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.ConfigurationException;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Creates the first SUPER_ADMIN at startup - the only account that can't be created through the API.
 *
 * <ul>
 *   <li>Runs only when no <em>active</em> SUPER_ADMIN exists; otherwise the settings are ignored
 *       (with a hint to remove them). If every SUPER_ADMIN is locked or disabled, the settings act as
 *       a break-glass recovery and create a new one.</li>
 *   <li>Never promotes an existing account: a username or e-mail already in use fails startup.</li>
 *   <li>The password policy applies; the password is never logged.</li>
 *   <li>Runs under the SUPER_ADMIN role lock, so two instances starting together create one admin.</li>
 * </ul>
 */
public final class AdminBootstrap {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final Optional<BootstrapAdminConfig> config;
    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final PasswordPolicy passwordPolicy;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;

    public AdminBootstrap(Optional<BootstrapAdminConfig> config, UserRepository users, PasswordHasher passwordHasher,
                          PasswordPolicy passwordPolicy, TransactionOperations transactions, AuditLogger auditLogger) {
        this.config = Objects.requireNonNull(config, "config");
        this.users = Objects.requireNonNull(users, "users");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.passwordPolicy = Objects.requireNonNull(passwordPolicy, "passwordPolicy");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
    }

    /**
     * @return whether a SUPER_ADMIN was created
     * @throws ConfigurationException if the settings are unusable (policy violation, account exists)
     */
    public boolean run() {
        boolean activeSuperAdmin = users.countActiveWithRole(RoleCode.SUPER_ADMIN) > 0;
        if (config.isEmpty()) {
            if (!activeSuperAdmin) {
                log.warn("No active SUPER_ADMIN exists. Set PPMS_BOOTSTRAP_ADMIN_USERNAME, _EMAIL, _PASSWORD and "
                        + "_FULL_NAME to create one at the next start.");
            }
            return false;
        }
        if (activeSuperAdmin) {
            log.info("An active SUPER_ADMIN exists; the PPMS_BOOTSTRAP_ADMIN_* settings are ignored and can be removed");
            return false;
        }
        BootstrapAdminConfig admin = config.get();
        List<String> violations = passwordPolicy.check(admin.password(), admin.username(), admin.email());
        if (!violations.isEmpty()) {
            throw new ConfigurationException("bootstrap.admin.password " + String.join("; ", violations));
        }
        String hash = passwordHasher.hash(admin.password());   // slow; outside the transaction

        return transactions.inTransaction(() -> {
            users.lockRole(RoleCode.SUPER_ADMIN);
            if (users.countActiveWithRole(RoleCode.SUPER_ADMIN) > 0) {
                return false;   // another instance created one while we were hashing
            }
            if (users.existsByUsername(admin.username()) || users.existsByEmail(admin.email())) {
                throw new ConfigurationException("bootstrap.admin username or e-mail belongs to an existing account; "
                        + "refusing to promote it - choose a new username and e-mail");
            }
            User user = new User(admin.username(), admin.email(), hash, admin.fullName());
            user.grant(RoleCode.SUPER_ADMIN);
            User saved = users.save(user);
            auditLogger.record(new AuditEvent("SUPER_ADMIN_BOOTSTRAPPED", "User", saved.id(), null,
                    Map.of("username", saved.username()), RequestMetadata.none()));
            log.warn("Created SUPER_ADMIN '{}' from the bootstrap settings; remove PPMS_BOOTSTRAP_ADMIN_* now",
                    saved.username());
            return true;
        });
    }
}
