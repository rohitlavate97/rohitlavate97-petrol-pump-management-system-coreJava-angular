package com.petrolpump.config;

import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorsConfigTest {

    private static CorsConfig config(Set<String> origins, boolean credentials) {
        return new CorsConfig(origins, CorsConfig.DEFAULT_METHODS, CorsConfig.DEFAULT_ALLOWED_HEADERS,
                CorsConfig.DEFAULT_EXPOSED_HEADERS, credentials, 600);
    }

    @Test
    @DisplayName("reads a comma-separated origin list with defaults for the rest")
    void fromProperties() {
        CorsConfig config = CorsConfig.from(ApplicationProperties.of(Map.of(
                "cors.allowed-origins", " http://localhost:4200 , https://ppms.example.com ,",
                "cors.max-age-seconds", "120")));

        assertEquals(Set.of("http://localhost:4200", "https://ppms.example.com"), config.allowedOrigins());
        assertTrue(config.allowCredentials());
        assertEquals(120L, config.maxAgeSeconds());
    }

    @Test
    @DisplayName("origin matching is exact")
    void exactOriginMatch() {
        CorsConfig config = config(Set.of("http://localhost:4200"), true);

        assertTrue(config.isOriginAllowed("http://localhost:4200"));
        assertFalse(config.isOriginAllowed("http://localhost:4201"));
        assertFalse(config.isOriginAllowed("http://localhost:4200.evil.com"));
        assertFalse(config.isOriginAllowed("https://localhost:4200"));
    }

    @Test
    @DisplayName("wildcard origin is refused together with credentials")
    void wildcardWithCredentials() {
        assertThrows(ConfigurationException.class, () -> config(Set.of("*"), true));
        assertTrue(config(Set.of("*"), false).isOriginAllowed("https://anything.example"));
    }

    @Test
    @DisplayName("malformed origins are rejected at startup")
    void malformedOrigins() {
        assertThrows(ConfigurationException.class, () -> config(Set.of("localhost:4200"), true));
        assertThrows(ConfigurationException.class, () -> config(Set.of("http://localhost:4200/"), true));
        assertThrows(ConfigurationException.class, () -> config(Set.of("http://localhost:4200/app"), true));
        assertThrows(ConfigurationException.class, () -> config(Set.of("ftp://files.example.com"), true));
    }

    @Test
    @DisplayName("requested headers are compared case-insensitively")
    void headers() {
        CorsConfig config = config(Set.of("http://localhost:4200"), true);

        assertTrue(config.areHeadersAllowed(List.of("authorization", "Content-Type")));
        assertFalse(config.areHeadersAllowed(List.of("Authorization", "X-Debug")));
        assertTrue(config.isMethodAllowed("PATCH"));
        assertFalse(config.isMethodAllowed("TRACE"));
    }

    @Test
    @DisplayName("negative max age is rejected")
    void negativeMaxAge() {
        assertThrows(ConfigurationException.class, () -> new CorsConfig(Set.of(), List.of(), List.of(), List.of(), false, -1));
    }
}
