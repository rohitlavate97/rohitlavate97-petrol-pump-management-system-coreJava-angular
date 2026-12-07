package com.petrolpump.service.auth;

import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real hasher (fast cost), in-memory repository with real uniqueness, recording audit log. */
class DefaultRegistrationServiceTest {

    private static final String PASSWORD = "tanker arrives every tuesday";
    private static final Instant NOW = Instant.parse("2026-11-23T04:30:00Z");
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9");

    private InMemoryUserRepository users;
    private RecordingAuditLogger audit;
    private PasswordHasher hasher;
    private DefaultRegistrationService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserRepository(Clock.fixed(NOW, ZoneOffset.UTC));
        audit = new RecordingAuditLogger();
        hasher = new PasswordHasher(4);
        service = new DefaultRegistrationService(users, hasher, TransactionOperations.passThrough(), audit);
    }

    private static RegisterRequest request(String username, String email) {
        return new RegisterRequest(username, email, PASSWORD, "Asha Kulkarni", "9876543210");
    }

    @Test
    @DisplayName("creates a CUSTOMER with a hashed password and returns the public profile")
    void registers() {
        UserResponse response = service.register(request("Asha.K", "Asha.K@Example.in"), METADATA);

        assertEquals("asha.k", response.username());
        assertEquals("asha.k@example.in", response.email());
        assertEquals(List.of("CUSTOMER"), response.roles());
        assertEquals("ACTIVE", response.status());
        assertEquals(NOW, response.createdAt());
        User stored = users.findByUsername("asha.k").orElseThrow();
        assertTrue(hasher.matches(PASSWORD, stored.passwordHash()));
        assertFalse(stored.passwordHash().contains(PASSWORD));
        assertTrue(stored.hasRole(RoleCode.CUSTOMER));
    }

    @Test
    @DisplayName("writes one audit event with request metadata and no secrets")
    void audits() {
        UserResponse response = service.register(request("asha.k", "asha@example.in"), METADATA);

        AuditEvent event = audit.events().get(0);
        assertEquals(1, audit.events().size());
        assertEquals("USER_REGISTERED", event.action());
        assertEquals(response.id(), event.entityId());
        assertEquals(Map.of("username", "asha.k", "roles", "CUSTOMER"), event.changes());
        assertEquals(METADATA, event.metadata());
    }

    @Test
    @DisplayName("a taken username or e-mail (any case) is a 409 naming the field; nothing is audited")
    void duplicates() {
        service.register(request("asha.k", "asha@example.in"), METADATA);

        DuplicateResourceException name = assertThrows(DuplicateResourceException.class,
                () -> service.register(request("ASHA.K", "other@example.in"), METADATA));
        DuplicateResourceException email = assertThrows(DuplicateResourceException.class,
                () -> service.register(request("ravi", "ASHA@example.in"), METADATA));

        assertEquals("User with username 'asha.k' already exists", name.getMessage());
        assertEquals("User with email 'asha@example.in' already exists", email.getMessage());
        assertEquals(409, name.status());
        assertEquals(1, audit.events().size());
    }

    @Test
    @DisplayName("the race past the pre-check is caught from the unique index and mapped to the same 409")
    void concurrentRegistrationRace() {
        // Pre-checks see nothing (as if the competing insert had not committed yet) ...
        InMemoryUserRepository racing = new InMemoryUserRepository(Clock.fixed(NOW, ZoneOffset.UTC)) {
            @Override
            public boolean existsByUsername(String username) {
                return false;
            }

            @Override
            public boolean existsByEmail(String email) {
                return false;
            }
        };
        racing.save(new User("asha.k", "asha@example.in", hasher.hash(PASSWORD), "Asha"));
        DefaultRegistrationService racingService =
                new DefaultRegistrationService(racing, hasher, TransactionOperations.passThrough(), audit);

        // ... but the insert hits the unique index.
        DuplicateResourceException e = assertThrows(DuplicateResourceException.class,
                () -> racingService.register(request("asha.k", "new@example.in"), METADATA));

        assertTrue(e.getMessage().contains("username"));
        assertTrue(audit.events().isEmpty());
    }

    @Test
    @DisplayName("other integrity violations are not disguised as duplicates")
    void otherViolationsPropagate() {
        DataIntegrityViolationException check = new DataIntegrityViolationException(
                DataIntegrityViolationException.Kind.CHECK, "users_phone_format", "check failed", null);
        InMemoryUserRepository failing = new InMemoryUserRepository(Clock.fixed(NOW, ZoneOffset.UTC)) {
            @Override
            public User save(User user) {
                throw check;
            }
        };

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> new DefaultRegistrationService(failing, hasher, TransactionOperations.passThrough(), audit)
                        .register(request("asha.k", "asha@example.in"), METADATA));

        assertSame(check, thrown);
    }
}
