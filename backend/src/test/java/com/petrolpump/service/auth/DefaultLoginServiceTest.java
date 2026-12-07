package com.petrolpump.service.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.SecurityConfig;
import com.petrolpump.dto.auth.LoginRequest;
import com.petrolpump.dto.auth.LoginResponse;
import com.petrolpump.entity.User;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.InvalidCredentialsException;
import com.petrolpump.repository.auth.InMemoryRefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultLoginServiceTest {

    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String PASSWORD = "tanker arrives every tuesday";
    private static final Instant T0 = Instant.parse("2026-11-24T04:30:00Z");
    private static final RequestMetadata METADATA = new RequestMetadata("req-7", "203.0.113.9");

    private static final class MovableClock extends Clock {
        Instant now = T0;

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MovableClock clock = new MovableClock();
    private final SecurityConfig config = new SecurityConfig(4, SECRET, "ppms", "ppms-api",
            Duration.ofMinutes(15), 3, Duration.ofMinutes(15));
    private InMemoryUserRepository users;
    private RecordingAuditLogger audit;
    private JwtService jwt;
    private PasswordHasher hasher;
    private long ashaId;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserRepository(clock);
        audit = new RecordingAuditLogger();
        jwt = new JwtService(config, clock);
        hasher = new PasswordHasher(4);
        User asha = new User("asha.k", "asha@example.in", hasher.hash(PASSWORD), "Asha Kulkarni");
        asha.grant(RoleCode.EMPLOYEE);
        ashaId = users.save(asha).id();
    }

    private LoginService service(PasswordHasher serviceHasher) {
        SessionService sessions = new SessionService(new RefreshTokenService(new InMemoryRefreshTokenRepository(), users,
                TransactionOperations.passThrough(), audit, new RefreshTokenConfig(Duration.ofDays(7), true), clock), jwt, config);
        return new DefaultLoginService(users, serviceHasher, sessions, TransactionOperations.passThrough(), audit, config, clock);
    }

    private LoginResponse login(String identifier, String password) {
        return service(hasher).login(new LoginRequest(identifier, password), METADATA).body();
    }

    private InvalidCredentialsException rejected(String identifier, String password) {
        return assertThrows(InvalidCredentialsException.class, () -> login(identifier, password));
    }

    private AuditEvent lastAudit() {
        List<AuditEvent> events = audit.events();
        return events.get(events.size() - 1);
    }

    @Test
    @DisplayName("username or e-mail (any case) + password: a bearer token for the user's principal")
    void success() {
        LoginResponse byName = login("ASHA.K", PASSWORD);
        LoginResponse byEmail = login("Asha@Example.IN", PASSWORD);

        assertEquals("Bearer", byName.tokenType());
        assertEquals(900L, byName.expiresIn());
        assertEquals(T0.plus(Duration.ofMinutes(15)), byName.expiresAt());
        assertEquals(new AuthenticatedUser(ashaId, "asha.k", Set.of(RoleCode.EMPLOYEE)), jwt.verify(byName.accessToken()));
        assertEquals("asha.k", byEmail.user().username());
        assertEquals(T0, users.findById(ashaId).orElseThrow().lastLoginAt());
        assertEquals("LOGIN_SUCCEEDED", lastAudit().action());
        assertEquals(ashaId, lastAudit().actorUserId());
    }

    @Test
    @DisplayName("unknown user and wrong password are indistinguishable to the client; reasons are audited")
    void sameErrorForEveryFailure() {
        InvalidCredentialsException unknown = rejected("nobody", PASSWORD);
        AuditEvent unknownAudit = lastAudit();
        InvalidCredentialsException wrong = rejected("asha.k", "wrong password entirely");
        AuditEvent wrongAudit = lastAudit();

        assertEquals(unknown.getMessage(), wrong.getMessage());
        assertEquals(unknown.errorCode(), wrong.errorCode());
        assertEquals("INVALID_CREDENTIALS", wrong.errorCode());
        assertEquals("UNKNOWN_USER", unknownAudit.changes().get("reason"));
        assertNull(unknownAudit.entityId());
        assertEquals("BAD_PASSWORD", wrongAudit.changes().get("reason"));
        assertEquals(ashaId, wrongAudit.entityId());
        assertEquals(1, users.findById(ashaId).orElseThrow().failedLoginAttempts());
    }

    @Test
    @DisplayName("audit events never contain the attempted password")
    void noPasswordInAudit() {
        rejected("asha.k", "my secret guess 123");
        login("asha.k", PASSWORD);

        for (AuditEvent event : audit.events()) {
            assertFalse(event.changes().toString().contains("my secret guess"), event.toString());
            assertFalse(event.changes().toString().contains(PASSWORD), event.toString());
        }
    }

    @Test
    @DisplayName("the threshold locks the account; even the right password is refused until the lock expires")
    void lockout() {
        rejected("asha.k", "guess one is wrong");
        rejected("asha.k", "guess two is wrong");
        rejected("asha.k", "guess three is wrong");   // threshold 3 -> locked for 15 minutes
        assertEquals(T0.plus(Duration.ofMinutes(15)).toString(), lastAudit().changes().get("lockedUntil"));

        rejected("asha.k", PASSWORD);
        assertEquals("TEMPORARILY_LOCKED", lastAudit().changes().get("reason"));

        clock.now = T0.plus(Duration.ofMinutes(15));
        assertEquals("asha.k", login("asha.k", PASSWORD).user().username());
        assertEquals(0, users.findById(ashaId).orElseThrow().failedLoginAttempts());
    }

    @Test
    @DisplayName("locked or disabled accounts cannot log in, even with the right password")
    void inactiveAccounts() {
        for (UserStatus status : new UserStatus[] {UserStatus.LOCKED, UserStatus.DISABLED}) {
            User user = users.findById(ashaId).orElseThrow();
            user.changeStatus(status);
            users.save(user);

            rejected("asha.k", PASSWORD);

            assertEquals("ACCOUNT_" + status, lastAudit().changes().get("reason"));
        }
    }

    @Test
    @DisplayName("a hash made with a lower cost is upgraded on successful login")
    void rehashOnLogin() {
        PasswordHasher stronger = new PasswordHasher(5);

        service(stronger).login(new LoginRequest("asha.k", PASSWORD), METADATA);

        String stored = users.findById(ashaId).orElseThrow().passwordHash();
        assertTrue(stored.startsWith("$2a$05$"), stored);
        assertTrue(stronger.matches(PASSWORD, stored));
        assertEquals(Boolean.TRUE, lastAudit().changes().get("bcryptCostUpgraded"));
    }

    @Test
    @DisplayName("the response carries the public profile, never the hash")
    void noHashInResponse() {
        LoginResponse response = login("asha.k", PASSWORD);

        assertFalse(response.toString().contains(response.accessToken()), "token masked in toString");
        assertEquals(List.of("EMPLOYEE"), response.user().roles());
    }

    @Test
    @DisplayName("a successful login also starts a refresh-token session")
    void startsSession() {
        AuthSession session = service(hasher).login(new LoginRequest("asha.k", PASSWORD), METADATA);

        assertEquals(43, session.refreshToken().value().length());
        assertEquals(T0.plus(Duration.ofDays(7)), session.refreshToken().expiresAt());
    }
}
