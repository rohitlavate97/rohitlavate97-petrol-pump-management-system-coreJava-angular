package com.petrolpump.repository.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Semantics on the fake; the SQL version runs in the PostgreSQL test. */
class PasswordResetTokenRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-11-26T04:30:00Z");
    private static final Instant EXPIRY = NOW.plusSeconds(1800);

    private final InMemoryPasswordResetTokenRepository tokens = new InMemoryPasswordResetTokenRepository();

    @Test
    @DisplayName("an unused, unexpired token is found and can be consumed exactly once")
    void consumeOnce() {
        tokens.insert(7, "a".repeat(64), EXPIRY, NOW);

        assertEquals(Optional.of(7L), tokens.findActiveUserId("a".repeat(64), NOW));
        assertTrue(tokens.consume("a".repeat(64), NOW));
        assertFalse(tokens.consume("a".repeat(64), NOW));
        assertEquals(Optional.empty(), tokens.findActiveUserId("a".repeat(64), NOW));
    }

    @Test
    @DisplayName("expired tokens are neither found nor consumable")
    void expired() {
        tokens.insert(7, "b".repeat(64), EXPIRY, NOW);

        assertEquals(Optional.empty(), tokens.findActiveUserId("b".repeat(64), EXPIRY));
        assertFalse(tokens.consume("b".repeat(64), EXPIRY));
    }

    @Test
    @DisplayName("invalidateForUser retires all of a user's unused tokens")
    void invalidate() {
        tokens.insert(7, "c".repeat(64), EXPIRY, NOW);
        tokens.insert(7, "d".repeat(64), EXPIRY, NOW);
        tokens.insert(8, "e".repeat(64), EXPIRY, NOW);

        assertEquals(2, tokens.invalidateForUser(7, NOW));
        assertTrue(tokens.findActiveUserId("e".repeat(64), NOW).isPresent());
    }

    @Test
    @DisplayName("deleteExpired removes rows past their expiry, used or not")
    void deleteExpired() {
        tokens.insert(7, "f".repeat(64), EXPIRY, NOW);
        tokens.consume("f".repeat(64), NOW);

        assertEquals(0, tokens.deleteExpired(EXPIRY));
        assertEquals(1, tokens.deleteExpired(EXPIRY.plusSeconds(1)));
    }
}
