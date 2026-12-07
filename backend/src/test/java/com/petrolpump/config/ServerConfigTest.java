package com.petrolpump.config;

import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerConfigTest {

    @Test
    @DisplayName("uses defaults when nothing is configured")
    void defaults() {
        ServerConfig config = ServerConfig.from(ApplicationProperties.of(Map.of()));

        assertEquals(new ServerConfig("0.0.0.0", 8080, 16, 0, 5), config);
    }

    @Test
    @DisplayName("reads configured values")
    void configuredValues() {
        ServerConfig config = ServerConfig.from(ApplicationProperties.of(Map.of(
                "server.host", "127.0.0.1",
                "server.port", "9000",
                "server.thread-pool-size", "8")));

        assertEquals("127.0.0.1", config.host());
        assertEquals(9000, config.port());
        assertEquals(8, config.threadPoolSize());
    }

    @Test
    @DisplayName("port 0 (OS-assigned) is allowed")
    void ephemeralPortAllowed() {
        assertDoesNotThrow(() -> new ServerConfig("localhost", 0, 1, 0, 0));
    }

    @Test
    @DisplayName("out-of-range port is rejected with the key in the message")
    void invalidPort() {
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> new ServerConfig("localhost", 70_000, 4, 0, 5));

        assertTrue(ex.getMessage().contains("server.port"));
        assertThrows(ConfigurationException.class, () -> new ServerConfig("localhost", -1, 4, 0, 5));
    }

    @Test
    @DisplayName("thread pool must have at least one thread")
    void invalidThreadPool() {
        assertThrows(ConfigurationException.class, () -> new ServerConfig("localhost", 8080, 0, 0, 5));
    }

    @Test
    @DisplayName("blank host is rejected")
    void blankHost() {
        assertThrows(ConfigurationException.class, () -> new ServerConfig("  ", 8080, 4, 0, 5));
    }

    @Test
    @DisplayName("shutdown grace period is capped")
    void graceTooLong() {
        assertThrows(ConfigurationException.class, () -> new ServerConfig("localhost", 8080, 4, 0, 61));
    }
}
