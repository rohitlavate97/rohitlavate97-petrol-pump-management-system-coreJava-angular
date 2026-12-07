package com.petrolpump.service.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.entity.RefreshToken;
import com.petrolpump.entity.User;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.repository.auth.InMemoryRefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.OpaqueTokens;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefreshTokenServiceTest {

    private static final Instant T0 = Instant.parse("2026-11-25T04:30:00Z");
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "Mozilla/5.0 Test");

    private static final class MovableClock extends Clock {
        volatile Instant now = T0;

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MovableClock clock = new MovableClock();
    private InMemoryRefreshTokenRepository tokens;
    private InMemoryUserRepository users;
    private RecordingAuditLogger audit;
    private RefreshTokenService service;
    private long userId;

    @BeforeEach
    void setUp() {
        tokens = new InMemoryRefreshTokenRepository();
        users = new InMemoryUserRepository(clock);
        audit = new RecordingAuditLogger();
        userId = users.save(new User("asha.k", "asha@example.in", "$2a$04$hash", "Asha")).id();
        service = new RefreshTokenService(tokens, users, TransactionOperations.passThrough(), audit,
                new RefreshTokenConfig(Duration.ofDays(7), true), clock);
    }

    private RefreshToken stored(String token) {
        return tokens.findByHash(OpaqueTokens.hash(token)).orElseThrow();
    }

    private List<String> auditActions() {
        return audit.events().stream().map(AuditEvent::action).toList();
    }

    @Test
    @DisplayName("issue stores only the hash, with a 7-day expiry, in a new family")
    void issue() {
        RefreshTokenService.IssuedRefreshToken issued = service.issue(userId, METADATA);

        assertEquals(T0.plus(Duration.ofDays(7)), issued.expiresAt());
        assertTrue(tokens.all().stream().noneMatch(row -> row.tokenHash().equals(issued.value())));
        assertEquals(userId, stored(issued.value()).userId());
        assertFalse(issued.toString().contains(issued.value()));
    }

    @Test
    @DisplayName("rotate consumes the token and returns a successor in the same family")
    void rotate() {
        String first = service.issue(userId, METADATA).value();

        RefreshTokenService.Rotation rotation = service.rotate(first, METADATA);

        String second = rotation.refreshToken().value();
        assertNotEquals(first, second);
        assertEquals("asha.k", rotation.user().username());
        assertTrue(stored(first).isRevoked());
        assertEquals(stored(second).id(), stored(first).replacedById());
        assertEquals(stored(first).familyId(), stored(second).familyId());
        assertFalse(stored(second).isRevoked());
        assertEquals(List.of("SESSION_REFRESHED"), auditActions());
    }

    @Test
    @DisplayName("reusing a rotated token revokes the whole family - the thief's successor dies too")
    void reuseDetection() {
        String original = service.issue(userId, METADATA).value();
        String successor = service.rotate(original, METADATA).refreshToken().value();

        assertThrows(UnauthenticatedException.class, () -> service.rotate(original, METADATA));

        assertTrue(stored(successor).isRevoked(), "the family is revoked");
        assertThrows(UnauthenticatedException.class, () -> service.rotate(successor, METADATA));
        assertTrue(auditActions().contains("REFRESH_TOKEN_REUSE"));
    }

    @Test
    @DisplayName("unknown, blank, expired tokens are rejected")
    void invalidTokens() {
        assertThrows(UnauthenticatedException.class, () -> service.rotate(null, METADATA));
        assertThrows(UnauthenticatedException.class, () -> service.rotate("  ", METADATA));
        assertThrows(UnauthenticatedException.class, () -> service.rotate(OpaqueTokens.generate(), METADATA));

        String token = service.issue(userId, METADATA).value();
        clock.now = T0.plus(Duration.ofDays(7));
        assertThrows(UnauthenticatedException.class, () -> service.rotate(token, METADATA));
    }

    @Test
    @DisplayName("an account disabled since login cannot refresh, and its session is ended")
    void inactiveAccount() {
        String token = service.issue(userId, METADATA).value();
        User user = users.findById(userId).orElseThrow();
        user.changeStatus(UserStatus.DISABLED);
        users.save(user);

        assertThrows(UnauthenticatedException.class, () -> service.rotate(token, METADATA));

        assertTrue(stored(token).isRevoked());
    }

    @Test
    @DisplayName("logout revokes the session; it is idempotent and a logged-out token is not treated as theft")
    void logout() {
        String token = service.issue(userId, METADATA).value();

        service.logout(token, METADATA);
        service.logout(token, METADATA);
        service.logout(OpaqueTokens.generate(), METADATA);
        service.logout(null, METADATA);

        assertTrue(stored(token).isRevoked());
        assertThrows(UnauthenticatedException.class, () -> service.rotate(token, METADATA));
        assertEquals(List.of("LOGOUT"), auditActions());
    }

    @Test
    @DisplayName("16 simultaneous refreshes with one token: exactly one wins, the losers revoke the family")
    void concurrentRefresh() throws Exception {
        String token = service.issue(userId, METADATA).value();
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<String> successors = new ArrayList<>();
        int failures = 0;
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return service.rotate(token, METADATA).refreshToken().value();
                }));
            }
            start.countDown();
            for (Future<String> result : results) {
                try {
                    successors.add(result.get(10, TimeUnit.SECONDS));
                } catch (ExecutionException e) {
                    assertTrue(e.getCause() instanceof UnauthenticatedException, String.valueOf(e.getCause()));
                    failures++;
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, successors.size());
        assertEquals(threads - 1, failures);
        assertTrue(stored(successors.get(0)).isRevoked(), "a concurrent reuse is treated as theft");
    }
}
