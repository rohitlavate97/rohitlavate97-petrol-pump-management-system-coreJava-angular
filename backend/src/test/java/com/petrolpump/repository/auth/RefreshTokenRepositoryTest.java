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

    private static RefreshTokenRepository.NewRefreshToken successor(UUID family, String hash) {
        return new RefreshTokenRepository.NewRefreshToken(7, hash, family, NOW.plusSeconds(3600), "test-agent", "127.0.0.1", NOW);
    }

    @Test
    @DisplayName("rotate succeeds once: revokes, stores and links the successor")
    void singleUse() {
        UUID family = UUID.randomUUID();
        long first = insert(family, "a".repeat(64));

        long second = tokens.rotate(first, successor(family, "b".repeat(64)), NOW).orElseThrow();

        RefreshToken rotated = tokens.findByHash("a".repeat(64)).orElseThrow();
        assertTrue(rotated.isRevoked());
        assertTrue(rotated.wasRotated());
        assertEquals(second, rotated.replacedById());
        assertFalse(tokens.findByHash("b".repeat(64)).orElseThrow().isRevoked());
        assertTrue(tokens.rotate(first, successor(family, "x".repeat(64)), NOW).isEmpty(), "second rotation loses");
        assertTrue(tokens.findByHash("x".repeat(64)).isEmpty(), "the loser stores nothing");
    }

    @Test
    @DisplayName("of many concurrent rotations exactly one wins")
    void concurrentSingleWinner() throws Exception {
        UUID family = UUID.randomUUID();
        long id = insert(family, "c".repeat(64));
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String hash = String.format("%064d", i);
                results.add(pool.submit(() -> {
                    start.await();
                    return tokens.rotate(id, successor(family, hash), NOW).isPresent();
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
        long alreadyRotated = insert(family, "e".repeat(64));
        tokens.rotate(alreadyRotated, successor(family, "g".repeat(64)), NOW);
        insert(UUID.randomUUID(), "f".repeat(64));

        assertEquals(2, tokens.revokeFamily(family, NOW), "d and the successor g; e was already revoked");
        assertFalse(tokens.findByHash("f".repeat(64)).orElseThrow().isRevoked());
    }

    @Test
    @DisplayName("long user agents are truncated to the column size")
    void truncate() {
        assertEquals(255, JdbcRefreshTokenRepository.truncate("x".repeat(400), 255).length());
        assertEquals("ok", JdbcRefreshTokenRepository.truncate("ok", 255));
    }

    @Test
    @DisplayName("revokeAllForUser ends every session of that user only")
    void revokeAllForUser() {
        insert(UUID.randomUUID(), "1".repeat(64));
        insert(UUID.randomUUID(), "2".repeat(64));
        long other = tokens.insert(new RefreshTokenRepository.NewRefreshToken(8, "3".repeat(64), UUID.randomUUID(),
                NOW.plusSeconds(3600), null, null, NOW));

        assertEquals(2, tokens.revokeAllForUser(7, NOW));
        assertFalse(tokens.all().stream().filter(row -> row.id() == other).findFirst().orElseThrow().isRevoked());
    }

    @Test
    @DisplayName("deleteExpired removes only tokens that expired before the cutoff")
    void deleteExpired() {
        insert(UUID.randomUUID(), "4".repeat(64));   // expires NOW + 1h

        assertEquals(0, tokens.deleteExpired(NOW.plusSeconds(3600)));
        assertEquals(1, tokens.deleteExpired(NOW.plusSeconds(3601)));
        assertEquals(0, tokens.all().size());
    }
}
