package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefreshTokenConfigTest {

    @Test
    @DisplayName("defaults: 7 days, Secure cookie")
    void defaults() {
        RefreshTokenConfig config = RefreshTokenConfig.from(ApplicationProperties.of(Map.of()), Environment.PROD);

        assertEquals(Duration.ofDays(7), config.ttl());
        assertTrue(config.secureCookie());
    }

    @Test
    @DisplayName("an insecure cookie is allowed in development but refused in production")
    void secureInProduction() {
        ApplicationProperties insecure = ApplicationProperties.of(Map.of("security.refresh-cookie-secure", "false"));

        assertFalse(RefreshTokenConfig.from(insecure, Environment.DEV).secureCookie());
        assertThrows(ConfigurationException.class, () -> RefreshTokenConfig.from(insecure, Environment.PROD));
    }

    @Test
    @DisplayName("lifetime must be 1..90 days")
    void bounds() {
        assertThrows(ConfigurationException.class, () -> new RefreshTokenConfig(Duration.ofHours(23), true));
        assertThrows(ConfigurationException.class, () -> new RefreshTokenConfig(Duration.ofDays(91), true));
    }
}
