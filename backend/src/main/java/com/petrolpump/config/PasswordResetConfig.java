package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;

/**
 * Password-reset settings.
 *
 * @param tokenTtl how long a reset link works
 * @param resetUrl the frontend page that receives {@code ?token=...}
 * @param notifier how links reach users. There is no e-mail service yet: {@code LOG} writes the
 *                 link to the log for development; {@code DISABLED} accepts requests but sends
 *                 nothing. {@code LOG} is refused in production - a reset link in a log is an
 *                 account-takeover risk.
 */
public record PasswordResetConfig(Duration tokenTtl, String resetUrl, Notifier notifier) {

    public enum Notifier { LOG, DISABLED }

    public PasswordResetConfig {
        Objects.requireNonNull(tokenTtl, "tokenTtl");
        Objects.requireNonNull(notifier, "notifier");
        if (tokenTtl.compareTo(Duration.ofMinutes(5)) < 0 || tokenTtl.compareTo(Duration.ofHours(2)) > 0) {
            throw new ConfigurationException("security.password-reset.token-ttl-minutes must be between 5 and 120");
        }
        if (resetUrl == null || !(resetUrl.startsWith("https://") || resetUrl.startsWith("http://")) || resetUrl.contains("?")) {
            throw new ConfigurationException("security.password-reset.url must be an http(s) URL without a query string");
        }
    }

    public static PasswordResetConfig from(ApplicationProperties properties, Environment environment) {
        PasswordResetConfig config = new PasswordResetConfig(
                Duration.ofMinutes(properties.getInt("security.password-reset.token-ttl-minutes", 30)),
                properties.getString("security.password-reset.url", "http://localhost:4200/reset-password"),
                parseNotifier(properties.getString("security.password-reset.notifier", "disabled")));
        if (environment.isProduction()) {
            if (config.notifier() == Notifier.LOG) {
                throw new ConfigurationException("security.password-reset.notifier=log is not allowed in production");
            }
            if (!config.resetUrl().startsWith("https://")) {
                throw new ConfigurationException("security.password-reset.url must use https in production");
            }
        }
        return config;
    }

    private static Notifier parseNotifier(String value) {
        try {
            return Notifier.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ConfigurationException("security.password-reset.notifier must be 'log' or 'disabled'", e);
        }
    }

    /** The link sent to the user; the token is Base64url, safe in a query string as is. */
    public String linkFor(String token) {
        return resetUrl + "?token=" + token;
    }
}
