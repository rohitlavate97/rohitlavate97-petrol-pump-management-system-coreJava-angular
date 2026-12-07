package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;

import java.time.Duration;
import java.util.Objects;

/**
 * Refresh-token (session) settings.
 *
 * @param ttl          how long a refresh token - and so a session without activity - lasts
 * @param secureCookie whether the cookie carries {@code Secure} (HTTPS only). Must be true in
 *                     production; may be false for {@code http://localhost} development.
 */
public record RefreshTokenConfig(Duration ttl, boolean secureCookie) {

    public static final String COOKIE_NAME = "ppms_refresh";
    /** The cookie is only sent to the auth endpoints that need it - not with every API call. */
    public static final String COOKIE_PATH = "/api/v1/auth";

    public RefreshTokenConfig {
        Objects.requireNonNull(ttl, "ttl");
        if (ttl.compareTo(Duration.ofDays(1)) < 0 || ttl.compareTo(Duration.ofDays(90)) > 0) {
            throw new ConfigurationException("security.refresh-token-ttl-days must be between 1 and 90");
        }
    }

    /**
     * @throws ConfigurationException if production would send the refresh cookie over plain HTTP
     */
    public static RefreshTokenConfig from(ApplicationProperties properties, Environment environment) {
        RefreshTokenConfig config = new RefreshTokenConfig(
                Duration.ofDays(properties.getInt("security.refresh-token-ttl-days", 7)),
                properties.getBoolean("security.refresh-cookie-secure", true));
        if (environment.isProduction() && !config.secureCookie()) {
            throw new ConfigurationException("security.refresh-cookie-secure must be true in production");
        }
        return config;
    }
}
