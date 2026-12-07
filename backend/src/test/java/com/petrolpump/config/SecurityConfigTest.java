package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityConfigTest {

    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private static Map<String, String> properties(String... keyValues) {
        Map<String, String> map = new HashMap<>(Map.of("security.jwt-secret", SECRET));
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    private static SecurityConfig from(Environment environment, String... keyValues) {
        return SecurityConfig.from(ApplicationProperties.of(properties(keyValues)), environment);
    }

    @Test
    @DisplayName("defaults: cost 12, 15-minute tokens, lock after 5 failures for 15 minutes")
    void defaults() {
        SecurityConfig config = from(Environment.PROD);

        assertEquals(12, config.bcryptCost());
        assertEquals("ppms", config.jwtIssuer());
        assertEquals("ppms-api", config.jwtAudience());
        assertEquals(Duration.ofMinutes(15), config.accessTokenTtl());
        assertEquals(5, config.maxFailedLogins());
        assertEquals(Duration.ofMinutes(15), config.lockoutDuration());
        assertEquals(32, config.jwtSecret().length);
    }

    @Test
    @DisplayName("low BCrypt costs are allowed in dev/test but refused in production")
    void productionMinimum() {
        assertEquals(4, from(Environment.TEST, "security.bcrypt-cost", "4").bcryptCost());
        assertThrows(ConfigurationException.class, () -> from(Environment.PROD, "security.bcrypt-cost", "4"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.bcrypt-cost", "3"));
    }

    @Test
    @DisplayName("the JWT secret is required, must be Base64 and at least 256 bits")
    void secret() {
        ConfigurationException missing = assertThrows(ConfigurationException.class,
                () -> from(Environment.DEV, "security.jwt-secret", ""));
        assertTrue(missing.getMessage().contains("PPMS_JWT_SECRET"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.jwt-secret", "not base64 !"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.jwt-secret", "c2hvcnQ="));
    }

    @Test
    @DisplayName("token lifetime and lock-out settings are bounded")
    void bounds() {
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.access-token-ttl-minutes", "0"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.access-token-ttl-minutes", "61"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.login.max-failed-attempts", "2"));
        assertThrows(ConfigurationException.class, () -> from(Environment.DEV, "security.login.lockout-minutes", "0"));
    }

    @Test
    @DisplayName("toString never shows the signing key")
    void masksSecret() {
        String text = from(Environment.DEV).toString();

        assertFalse(text.contains(SECRET), text);
        assertTrue(text.contains("jwtSecret=****"), text);
    }
}
