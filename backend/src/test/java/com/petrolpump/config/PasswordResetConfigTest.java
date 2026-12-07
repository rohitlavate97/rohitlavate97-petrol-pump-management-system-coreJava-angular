package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordResetConfigTest {

    private static PasswordResetConfig from(Environment environment, String... keyValues) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return PasswordResetConfig.from(ApplicationProperties.of(map), environment);
    }

    @Test
    @DisplayName("defaults: 30 minutes, localhost frontend, notifier disabled")
    void defaults() {
        PasswordResetConfig config = from(Environment.DEV);

        assertEquals(Duration.ofMinutes(30), config.tokenTtl());
        assertEquals(PasswordResetConfig.Notifier.DISABLED, config.notifier());
        assertEquals("http://localhost:4200/reset-password?token=abc", config.linkFor("abc"));
    }

    @Test
    @DisplayName("the logging notifier works in development but is refused in production")
    void logNotifier() {
        assertEquals(PasswordResetConfig.Notifier.LOG, from(Environment.DEV, "security.password-reset.notifier", "Log").notifier());
        assertThrows(ConfigurationException.class, () -> from(Environment.PROD,
                "security.password-reset.notifier", "log", "security.password-reset.url", "https://pump.example/reset"));
    }

    @Test
    @DisplayName("production needs an https reset URL; unknown notifiers and bad values are rejected")
    void validation() {
        assertThrows(ConfigurationException.class, () -> from(Environment.PROD));
        assertEquals(PasswordResetConfig.Notifier.DISABLED,
                from(Environment.PROD, "security.password-reset.url", "https://pump.example/reset").notifier());
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.password-reset.notifier", "email"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.password-reset.url", "ftp://x"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.password-reset.url", "http://x/r?a=1"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.password-reset.token-ttl-minutes", "4"));
    }
}
