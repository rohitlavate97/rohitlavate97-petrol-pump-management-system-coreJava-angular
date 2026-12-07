package com.petrolpump.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpaqueTokensTest {

    @Test
    @DisplayName("tokens are 43 URL-safe characters and never repeat")
    void generate() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            String token = OpaqueTokens.generate();
            assertEquals(43, token.length());
            assertTrue(token.matches("[A-Za-z0-9_-]+"), token);
            assertTrue(seen.add(token), "duplicate token");
        }
    }

    @Test
    @DisplayName("the stored hash is deterministic SHA-256 hex and differs from the token")
    void hash() {
        String token = OpaqueTokens.generate();

        assertEquals(OpaqueTokens.hash(token), OpaqueTokens.hash(token));
        assertTrue(OpaqueTokens.hash(token).matches("[0-9a-f]{64}"));
        assertNotEquals(token, OpaqueTokens.hash(token));
        // Known vector: SHA-256("abc")
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", OpaqueTokens.hash("abc"));
    }
}
