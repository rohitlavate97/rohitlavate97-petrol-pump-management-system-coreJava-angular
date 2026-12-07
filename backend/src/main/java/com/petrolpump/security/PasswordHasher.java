package com.petrolpump.security;

import org.mindrot.jbcrypt.BCrypt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hashes and verifies passwords with BCrypt.
 *
 * <h2>Why BCrypt</h2>
 * A fast hash (SHA-256) lets an attacker with a stolen table test billions of guesses per second.
 * BCrypt is deliberately slow (tunable cost) and salted (a random salt is embedded in every hash,
 * so equal passwords give different hashes and precomputed tables are useless).
 *
 * <h2>The 72-byte limit</h2>
 * BCrypt only uses the first 72 bytes of its input and silently ignores the rest - a 100-character
 * passphrase, or a 30-character Hindi one (3 UTF-8 bytes per character), would be truncated. So the
 * password is first reduced to a fixed 44-character string: Base64 of its SHA-256 digest
 * ("bcrypt-sha256"). Base64 matters: the raw digest may contain zero bytes, which BCrypt
 * implementations treat as the end of the string.
 *
 * <p>Thread-safe and stateless apart from the configured cost.
 */
public final class PasswordHasher {

    private static final Logger log = LoggerFactory.getLogger(PasswordHasher.class);
    private static final Pattern COST = Pattern.compile("^\\$2[aby]?\\$(\\d{2})\\$");

    private final int cost;

    public PasswordHasher(int cost) {
        if (cost < 4 || cost > 30) {
            throw new IllegalArgumentException("BCrypt cost must be between 4 and 30");
        }
        this.cost = cost;
    }

    /** A new salted hash, e.g. {@code $2a$12$<22-char salt><31-char hash>} (60 characters). */
    public String hash(String rawPassword) {
        Objects.requireNonNull(rawPassword, "rawPassword");
        return BCrypt.hashpw(prehash(rawPassword), BCrypt.gensalt(cost));
    }

    /**
     * Constant-time verification (jBCrypt compares without early exit). A malformed stored hash
     * is treated as "does not match" rather than an error, so it cannot be used to probe accounts.
     */
    public boolean matches(String rawPassword, String storedHash) {
        if (rawPassword == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        try {
            return BCrypt.checkpw(prehash(rawPassword), storedHash);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            // jBCrypt throws IllegalArgumentException for a bad prefix and an index exception for
            // very short strings.
            log.warn("Stored password hash is malformed");
            return false;
        }
    }

    /**
     * Whether a stored hash was made with a lower cost than configured - after raising the cost,
     * hashes are upgraded on the next successful login (Phase 7C), when the password is known.
     */
    public boolean needsRehash(String storedHash) {
        Matcher matcher = COST.matcher(storedHash == null ? "" : storedHash);
        return !matcher.find() || Integer.parseInt(matcher.group(1)) < cost;
    }

    static String prehash(String rawPassword) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawPassword.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java platform", e);
        }
    }
}
