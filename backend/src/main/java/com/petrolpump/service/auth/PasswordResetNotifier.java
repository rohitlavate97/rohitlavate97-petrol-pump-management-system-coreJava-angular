package com.petrolpump.service.auth;

import com.petrolpump.config.PasswordResetConfig;
import com.petrolpump.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;

/**
 * Delivers password-reset links. An e-mail implementation plugs in here later without touching
 * the reset flow (open/closed principle).
 */
@FunctionalInterface
public interface PasswordResetNotifier {

    void sendResetLink(User user, String link, Instant expiresAt);

    /** The notifier selected by configuration. */
    static PasswordResetNotifier from(PasswordResetConfig config) {
        Logger log = LoggerFactory.getLogger(PasswordResetNotifier.class);
        return switch (config.notifier()) {
            // Development only (refused in production by PasswordResetConfig).
            case LOG -> (user, link, expiresAt) ->
                    log.warn("DEVELOPMENT ONLY - password reset link for {} (valid until {}): {}", user.username(), expiresAt, link);
            case DISABLED -> (user, link, expiresAt) ->
                    log.info("Password reset requested for user {} but no notifier is configured", user.id());
        };
    }
}
