package com.petrolpump.repository.user;

import com.petrolpump.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Login counter semantics, checked on the in-memory fake (the SQL version: integration test). */
class LoginCountersTest {

    private static final Instant NOW = Instant.parse("2026-11-24T04:30:00Z");
    private static final Instant LOCK_END = NOW.plusSeconds(900);

    private final InMemoryUserRepository users = new InMemoryUserRepository(Clock.fixed(NOW, ZoneOffset.UTC));

    private long newUser() {
        return users.save(new User("asha.k", "asha@example.in", "$2a$04$hash", "Asha")).id();
    }

    @Test
    @DisplayName("counts failures; the threshold locks the account and restarts the count")
    void lockAtThreshold() {
        long id = newUser();

        assertEquals(new UserRepository.FailedLogin(1, null), users.recordFailedLogin(id, 3, LOCK_END));
        assertEquals(new UserRepository.FailedLogin(2, null), users.recordFailedLogin(id, 3, LOCK_END));
        assertEquals(new UserRepository.FailedLogin(0, LOCK_END), users.recordFailedLogin(id, 3, LOCK_END));
    }

    @Test
    @DisplayName("a successful login resets the count and the lock")
    void successResets() {
        long id = newUser();
        users.recordFailedLogin(id, 1, LOCK_END);

        users.recordSuccessfulLogin(id, NOW);

        User user = users.findById(id).orElseThrow();
        assertEquals(0, user.failedLoginAttempts());
        assertNull(user.lockedUntil());
        assertEquals(NOW, user.lastLoginAt());
    }

    @Test
    @DisplayName("concurrent failures are all counted (no lost update)")
    void concurrentFailures() throws Exception {
        long id = newUser();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    users.recordFailedLogin(id, 100, LOCK_END);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(threads, users.findById(id).orElseThrow().failedLoginAttempts());
    }
}
