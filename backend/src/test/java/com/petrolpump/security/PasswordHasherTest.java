package com.petrolpump.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    /** Cost 4 (the minimum) keeps the tests fast; production uses 12. */
    private final PasswordHasher hasher = new PasswordHasher(4);

    @Test
    @DisplayName("hash has the BCrypt format with the configured cost")
    void format() {
        String hash = hasher.hash("correct horse battery staple");

        assertEquals(60, hash.length());
        assertTrue(hash.startsWith("$2a$04$"), hash);
    }

    @Test
    @DisplayName("the same password hashes differently each time (random salt) but verifies against both")
    void salted() {
        String first = hasher.hash("Fuel-Station-2026!");
        String second = hasher.hash("Fuel-Station-2026!");

        assertNotEquals(first, second);
        assertTrue(hasher.matches("Fuel-Station-2026!", first));
        assertTrue(hasher.matches("Fuel-Station-2026!", second));
        assertFalse(hasher.matches("fuel-station-2026!", first));
    }

    @Test
    @DisplayName("passwords differing only after byte 72 are different passwords")
    void beyondSeventyTwoBytes() {
        String common = "x".repeat(80);
        String hash = hasher.hash(common + "A");

        assertTrue(hasher.matches(common + "A", hash));
        assertFalse(hasher.matches(common + "B", hash), "plain BCrypt would accept this: it ignores bytes after 72");
    }

    @Test
    @DisplayName("multi-byte (Hindi) passphrases beyond 72 bytes are fully significant")
    void unicodePassphrase() {
        String phrase = "पेट्रोल पंप का पासवर्ड बहुत लंबा और सुरक्षित है";
        assertTrue(phrase.getBytes(StandardCharsets.UTF_8).length > 72);

        String hash = hasher.hash(phrase + "1");

        assertTrue(hasher.matches(phrase + "1", hash));
        assertFalse(hasher.matches(phrase + "2", hash));
    }

    @Test
    @DisplayName("pre-hash is a fixed 44-character Base64 string")
    void prehash() {
        assertEquals(44, PasswordHasher.prehash("a").length());
        assertEquals(44, PasswordHasher.prehash("a".repeat(10_000)).length());
    }

    @Test
    @DisplayName("null, blank or malformed stored hashes never match")
    void malformed() {
        assertFalse(hasher.matches("x", null));
        assertFalse(hasher.matches("x", " "));
        assertFalse(hasher.matches("x", "not-a-bcrypt-hash"));
        assertFalse(hasher.matches("x", "$"));
        assertFalse(hasher.matches(null, hasher.hash("x")));
    }

    @Test
    @DisplayName("needsRehash is true for weaker or unknown hashes")
    void rehash() {
        PasswordHasher stronger = new PasswordHasher(5);

        assertTrue(stronger.needsRehash(hasher.hash("x")));
        assertFalse(stronger.needsRehash(stronger.hash("x")));
        assertTrue(stronger.needsRehash("plaintext-from-a-legacy-import"));
    }

    @Test
    @DisplayName("cost outside jBCrypt's range is rejected")
    void costRange() {
        assertThrows(IllegalArgumentException.class, () -> new PasswordHasher(3));
        assertThrows(IllegalArgumentException.class, () -> new PasswordHasher(31));
    }
}
