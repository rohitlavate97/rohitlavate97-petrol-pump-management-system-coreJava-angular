package com.petrolpump.config;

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

class DatabaseConfigTest {

    private static Map<String, String> valid() {
        return new HashMap<>(Map.of(
                "db.url", "jdbc:postgresql://localhost:5432/ppms",
                "db.username", "ppms",
                "db.password", "s3cret-Pa55"));
    }

    private static DatabaseConfig from(Map<String, String> properties) {
        return DatabaseConfig.from(ApplicationProperties.of(properties));
    }

    @Test
    @DisplayName("reads settings with defaults for the pool")
    void defaults() {
        DatabaseConfig config = from(valid());

        assertEquals("jdbc:postgresql://localhost:5432/ppms", config.url());
        assertEquals(10, config.maximumPoolSize());
        assertEquals(2, config.minimumIdle());
        assertEquals(Duration.ofSeconds(5), config.connectionTimeout());
        assertTrue(config.migrateOnStartup());
    }

    @Test
    @DisplayName("password is required, with a hint about the environment variable")
    void passwordRequired() {
        Map<String, String> properties = valid();
        properties.put("db.password", "");

        ConfigurationException e = assertThrows(ConfigurationException.class, () -> from(properties));

        assertTrue(e.getMessage().contains("PPMS_DB_PASSWORD"));
    }

    @Test
    @DisplayName("toString never contains the password")
    void passwordMasked() {
        String text = from(valid()).toString();

        assertFalse(text.contains("s3cret-Pa55"), text);
        assertTrue(text.contains("password=****"), text);
        assertTrue(text.contains("url=jdbc:postgresql://localhost:5432/ppms"), text);
    }

    @Test
    @DisplayName("only PostgreSQL JDBC URLs are accepted")
    void url() {
        for (String bad : new String[] {"postgresql://localhost/ppms", "jdbc:mysql://localhost/ppms", ""}) {
            Map<String, String> properties = valid();
            properties.put("db.url", bad);

            assertThrows(ConfigurationException.class, () -> from(properties), bad);
        }
    }

    @Test
    @DisplayName("pool and timeout bounds are enforced")
    void bounds() {
        for (String[] bad : new String[][] {
                {"db.pool.maximum-size", "0"}, {"db.pool.maximum-size", "101"},
                {"db.pool.minimum-idle", "11"}, {"db.pool.minimum-idle", "-1"},
                {"db.connection-timeout-ms", "100"}, {"db.connection-timeout-ms", "60001"}}) {
            Map<String, String> properties = valid();
            properties.put(bad[0], bad[1]);

            assertThrows(ConfigurationException.class, () -> from(properties), bad[0] + "=" + bad[1]);
        }
    }

    @Test
    @DisplayName("the shipped application.properties declares every db key, with an empty password")
    void shippedProperties() {
        ApplicationProperties shipped = ApplicationProperties.load(ApplicationProperties.DEFAULT_RESOURCE,
                Map.of(), new java.util.Properties());

        for (String key : new String[] {"db.url", "db.username", "db.password", "db.pool.maximum-size",
                "db.pool.minimum-idle", "db.connection-timeout-ms", "db.migrate-on-startup"}) {
            assertTrue(shipped.contains(key), key);
        }
        assertTrue(shipped.get("db.password").isEmpty(), "no password may be committed");
    }
}
