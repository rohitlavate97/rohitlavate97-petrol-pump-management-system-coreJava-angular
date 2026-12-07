package com.petrolpump.service.bootstrap;

import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.BootstrapAdminConfig;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.ConfigurationException;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminBootstrapTest {

    private static final String PASSWORD = "diesel tanker arrives at dawn";

    private InMemoryUserRepository users;
    private RecordingAuditLogger audit;
    private final PasswordHasher hasher = new PasswordHasher(4);

    @BeforeEach
    void setUp() {
        users = new InMemoryUserRepository(Clock.systemUTC());
        audit = new RecordingAuditLogger();
    }

    private AdminBootstrap bootstrap(Optional<BootstrapAdminConfig> config) {
        return new AdminBootstrap(config, users, hasher, new PasswordPolicy(), TransactionOperations.passThrough(), audit);
    }

    private static Optional<BootstrapAdminConfig> config(String password) {
        return Optional.of(new BootstrapAdminConfig("owner", "owner@pump.example", password, "Station Owner"));
    }

    @Test
    @DisplayName("creates an active SUPER_ADMIN with a hashed password and audits it")
    void creates() {
        assertTrue(bootstrap(config(PASSWORD)).run());

        User owner = users.findByUsername("owner").orElseThrow();
        assertTrue(owner.hasRole(RoleCode.SUPER_ADMIN));
        assertTrue(hasher.matches(PASSWORD, owner.passwordHash()));
        assertEquals("SUPER_ADMIN_BOOTSTRAPPED", audit.events().get(0).action());
    }

    @Test
    @DisplayName("ignored once an active SUPER_ADMIN exists (second start)")
    void idempotent() {
        bootstrap(config(PASSWORD)).run();

        assertFalse(bootstrap(config(PASSWORD)).run());
        assertEquals(1L, users.count());
    }

    @Test
    @DisplayName("break-glass: with every SUPER_ADMIN disabled, new settings create a new one")
    void recovery() {
        User old = new User("old.root", "old@pump.example", "$2a$04$hash", "Old Root");
        old.grant(RoleCode.SUPER_ADMIN);
        old.changeStatus(UserStatus.DISABLED);
        users.save(old);

        assertTrue(bootstrap(config(PASSWORD)).run());
        assertEquals(1L, users.countActiveWithRole(RoleCode.SUPER_ADMIN));
    }

    @Test
    @DisplayName("never promotes an existing account; weak passwords stop startup")
    void refusals() {
        users.save(new User("owner", "someone@example.in", "$2a$04$hash", "Someone"));

        assertThrows(ConfigurationException.class, () -> bootstrap(config(PASSWORD)).run());
        ConfigurationException weak = assertThrows(ConfigurationException.class, () -> bootstrap(config("password123")).run());
        assertFalse(weak.getMessage().contains("password123"), "the password is never echoed");
        assertFalse(users.findByUsername("owner").orElseThrow().hasRole(RoleCode.SUPER_ADMIN));
    }

    @Test
    @DisplayName("no settings: a no-op (with a warning when no SUPER_ADMIN exists)")
    void noSettings() {
        assertFalse(bootstrap(Optional.empty()).run());
        assertEquals(0L, users.count());
    }

    @Test
    @DisplayName("settings are all or nothing, and the password is masked in toString")
    void config() {
        assertEquals(Optional.empty(), BootstrapAdminConfig.from(ApplicationProperties.of(Map.of())));
        ConfigurationException partial = assertThrows(ConfigurationException.class, () -> BootstrapAdminConfig.from(
                ApplicationProperties.of(Map.of("bootstrap.admin.username", "owner", "bootstrap.admin.password", PASSWORD))));
        assertTrue(partial.getMessage().contains("bootstrap.admin.email"), partial.getMessage());
        assertFalse(config(PASSWORD).orElseThrow().toString().contains(PASSWORD));
    }
}
