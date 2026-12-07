package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;

import java.time.Duration;
import java.util.Base64;
import java.util.Objects;

/**
 * Security settings.
 *
 * @param bcryptCost        BCrypt work factor: each +1 doubles hashing time (12 ≈ 250 ms)
 * @param jwtSecretBase64   HMAC key for access tokens, Base64, at least 256 bits; from
 *                          {@code PPMS_JWT_SECRET}, never logged
 * @param jwtIssuer         {@code iss} claim written and required
 * @param jwtAudience       {@code aud} claim written and required
 * @param accessTokenTtl    access-token lifetime (short: tokens can't be revoked individually)
 * @param maxFailedLogins   failures before a temporary lock-out
 * @param lockoutDuration   how long the lock-out lasts
 */
public record SecurityConfig(int bcryptCost,
                             String jwtSecretBase64,
                             String jwtIssuer,
                             String jwtAudience,
                             Duration accessTokenTtl,
                             int maxFailedLogins,
                             Duration lockoutDuration) {

    /** jBCrypt accepts 4..30; above 16 a single login would take tens of seconds. */
    public static final int MIN_COST = 4;
    public static final int MAX_COST = 16;
    public static final int MIN_PRODUCTION_COST = 10;
    /** HS256 needs a key of at least 256 bits (RFC 7518 section 3.2). */
    public static final int MIN_SECRET_BYTES = 32;

    public SecurityConfig {
        if (bcryptCost < MIN_COST || bcryptCost > MAX_COST) {
            throw new ConfigurationException("security.bcrypt-cost must be between " + MIN_COST + " and " + MAX_COST);
        }
        if (jwtSecretBase64 == null || jwtSecretBase64.isBlank()) {
            throw new ConfigurationException("security.jwt-secret is required: set PPMS_JWT_SECRET to Base64 of at least "
                    + MIN_SECRET_BYTES + " random bytes (e.g. `openssl rand -base64 32`)");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(jwtSecretBase64.strip());
        } catch (IllegalArgumentException e) {
            throw new ConfigurationException("security.jwt-secret must be Base64-encoded", e);
        }
        if (key.length < MIN_SECRET_BYTES) {
            throw new ConfigurationException("security.jwt-secret must decode to at least " + MIN_SECRET_BYTES
                    + " bytes (256 bits) but has " + key.length);
        }
        requireText(jwtIssuer, "security.jwt-issuer");
        requireText(jwtAudience, "security.jwt-audience");
        Objects.requireNonNull(accessTokenTtl, "accessTokenTtl");
        if (accessTokenTtl.compareTo(Duration.ofMinutes(1)) < 0 || accessTokenTtl.compareTo(Duration.ofMinutes(60)) > 0) {
            throw new ConfigurationException("security.access-token-ttl-minutes must be between 1 and 60");
        }
        if (maxFailedLogins < 3 || maxFailedLogins > 20) {
            throw new ConfigurationException("security.login.max-failed-attempts must be between 3 and 20");
        }
        Objects.requireNonNull(lockoutDuration, "lockoutDuration");
        if (lockoutDuration.compareTo(Duration.ofMinutes(1)) < 0 || lockoutDuration.compareTo(Duration.ofHours(24)) > 0) {
            throw new ConfigurationException("security.login.lockout-minutes must be between 1 and 1440");
        }
    }

    /**
     * @throws ConfigurationException in production if the BCrypt cost is below {@value #MIN_PRODUCTION_COST}
     */
    public static SecurityConfig from(ApplicationProperties properties, Environment environment) {
        SecurityConfig config = new SecurityConfig(
                properties.getInt("security.bcrypt-cost", 12),
                properties.getString("security.jwt-secret", null),
                properties.getString("security.jwt-issuer", "ppms"),
                properties.getString("security.jwt-audience", "ppms-api"),
                Duration.ofMinutes(properties.getInt("security.access-token-ttl-minutes", 15)),
                properties.getInt("security.login.max-failed-attempts", 5),
                Duration.ofMinutes(properties.getInt("security.login.lockout-minutes", 15)));
        if (environment.isProduction() && config.bcryptCost() < MIN_PRODUCTION_COST) {
            throw new ConfigurationException("security.bcrypt-cost must be at least " + MIN_PRODUCTION_COST + " in production");
        }
        return config;
    }

    /** Decoded HMAC key bytes. */
    public byte[] jwtSecret() {
        return Base64.getDecoder().decode(jwtSecretBase64.strip());
    }

    private static void requireText(String value, String key) {
        if (value == null || value.isBlank()) {
            throw new ConfigurationException(key + " must not be blank");
        }
    }

    /** Masks the signing key: the record's generated toString would print it. */
    @Override
    public String toString() {
        return "SecurityConfig[bcryptCost=" + bcryptCost + ", jwtSecret=****, jwtIssuer=" + jwtIssuer
                + ", jwtAudience=" + jwtAudience + ", accessTokenTtl=" + accessTokenTtl.toMinutes() + "m"
                + ", maxFailedLogins=" + maxFailedLogins + ", lockoutDuration=" + lockoutDuration.toMinutes() + "m]";
    }
}
