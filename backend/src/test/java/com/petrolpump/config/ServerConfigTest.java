package com.petrolpump.config;

import com.petrolpump.enums.ExecutorType;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerConfigTest {

    private static ServerConfig config(String host, int port, int threads, int queue, int grace) {
        return new ServerConfig(host, port, ExecutorType.PLATFORM, threads, queue, 0, grace);
    }

    @Test
    @DisplayName("uses defaults when nothing is configured")
    void defaults() {
        ServerConfig config = ServerConfig.from(ApplicationProperties.of(Map.of()));

        assertEquals(new ServerConfig("0.0.0.0", 8080, ExecutorType.PLATFORM, 16, 100, 0, 5), config);
    }

    @Test
    @DisplayName("reads configured values")
    void configuredValues() {
        ServerConfig config = ServerConfig.from(ApplicationProperties.of(Map.of(
                "server.host", "127.0.0.1",
                "server.port", "9000",
                "server.executor", "Virtual",
                "server.thread-pool-size", "8",
                "server.queue-capacity", "50")));

        assertEquals("127.0.0.1", config.host());
        assertEquals(9000, config.port());
        assertEquals(ExecutorType.VIRTUAL, config.executorType());
        assertEquals(8, config.threadPoolSize());
        assertEquals(50, config.queueCapacity());
    }

    @Test
    @DisplayName("unknown executor type is rejected")
    void unknownExecutor() {
        assertThrows(ConfigurationException.class, () -> ServerConfig.from(
                ApplicationProperties.of(Map.of("server.executor", "reactive"))));
    }

    @Test
    @DisplayName("port 0 (OS-assigned) is allowed")
    void ephemeralPortAllowed() {
        assertDoesNotThrow(() -> config("localhost", 0, 1, 1, 0));
    }

    @Test
    @DisplayName("out-of-range port is rejected with the key in the message")
    void invalidPort() {
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> config("localhost", 70_000, 4, 10, 5));

        assertTrue(ex.getMessage().contains("server.port"));
        assertThrows(ConfigurationException.class, () -> config("localhost", -1, 4, 10, 5));
    }

    @Test
    @DisplayName("thread pool must have at least one thread")
    void invalidThreadPool() {
        assertThrows(ConfigurationException.class, () -> config("localhost", 8080, 0, 10, 5));
    }

    @Test
    @DisplayName("queue capacity must be positive")
    void invalidQueue() {
        assertThrows(ConfigurationException.class, () -> config("localhost", 8080, 4, 0, 5));
    }

    @Test
    @DisplayName("blank host is rejected")
    void blankHost() {
        assertThrows(ConfigurationException.class, () -> config("  ", 8080, 4, 10, 5));
    }

    @Test
    @DisplayName("shutdown grace period is capped")
    void graceTooLong() {
        assertThrows(ConfigurationException.class, () -> config("localhost", 8080, 4, 10, 61));
    }
}
