package com.petrolpump.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Random bearer secrets (refresh tokens, password-reset tokens) and their storage hashes.
 *
 * <ul>
 *   <li>256 bits from {@link SecureRandom} - unguessable; Base64url so they fit cookies and URLs.</li>
 *   <li>Only {@code SHA-256(token)} is stored. Unlike passwords, these values are random and long,
 *       so a fast hash is enough: there is nothing to brute-force. A database leak then exposes no
 *       usable tokens.</li>
 * </ul>
 */
public final class OpaqueTokens {

    static final int TOKEN_BYTES = 32;

    /** Thread-safe; one instance avoids re-seeding cost per call. */
    private static final SecureRandom RANDOM = new SecureRandom();

    private OpaqueTokens() {
        throw new AssertionError("Utility class");
    }

    /** A new 43-character Base64url token (256 random bits, no padding). */
    public static String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** The 64-hex-character SHA-256 digest stored instead of the token. */
    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
    }
}
