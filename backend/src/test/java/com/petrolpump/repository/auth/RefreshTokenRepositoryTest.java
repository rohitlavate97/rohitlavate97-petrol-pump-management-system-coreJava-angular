package com.petrolpump.repository.auth;

import com.petrolpump.entity.RefreshToken;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Repository semantics on the in-memory fake; the SQL version runs in the PostgreSQL test. */
class RefreshTokenRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-11-25T04:30:00Z");

    private final InMemoryRefreshTokenRepository tokens = new InMemoryRefreshTokenRepository();

    private long insert(UUID family, String hash) {
        return tokens.insert(new RefreshTokenRepository.NewRefreshToken(7, hash, family, NOW.plusSeconds(3600),
                "test-agent", "127.0.0.1", NOW));
    }

    @Test
    @DisplayName("revokeIfActive succeeds once; rotation links the replacement")
    void singleUse() {
        UUID family = UUID.randomUUID();
        long first = insert(family, "a".repeat(64));

        assertTrue(tokens.revokeIfActive(first, NOW));
        assertFalse(tokens.revokeIfActive(first, NOW));

        long second = insert(family, "b".repeat(64));
        tokens.linkReplacement(first, second);
        RefreshToken rotated = tokens.findByHash("a".repeat(64)).orElseThrow();
        assertTrue(rotated.wasRotated());
        assertEquals(second, rotated.replacedById());
    }

    @Test
    @DisplayName("of many concurrent revocations exactly one wins")
    void concurrentSingleWinner() throws Exception {
        long id = insert(UUID.randomUUID(), "c".repeat(64));
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return tokens.revokeIfActive(id, NOW);
                }));
            }
            start.countDown();
            int winners = 0;
            for (Future<Boolean> result : results) {
                winners += result.get(5, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertEquals(1, winners);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("revokeFamily revokes only that family's active tokens")
    void family() {
        UUID family = UUID.randomUUID();
        insert(family, "d".repeat(64));
        long alreadyRevoked = insert(family, "e".repeat(64));
        tokens.revokeIfActive(alreadyRevoked, NOW);
        insert(UUID.randomUUID(), "f".repeat(64));

        assertEquals(1, tokens.revokeFamily(family, NOW));
        assertFalse(tokens.findByHash("f".repeat(64)).orElseThrow().isRevoked());
    }

    @Test
    @DisplayName("long user agents are truncated to the column size")
    void truncate() {
        assertEquals(255, JdbcRefreshTokenRepository.truncate("x".repeat(400), 255).length());
        assertEquals("ok", JdbcRefreshTokenRepository.truncate("ok", 255));
    }
}
