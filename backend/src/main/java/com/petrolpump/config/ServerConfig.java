package com.petrolpump.config;

import com.petrolpump.enums.ExecutorType;
import com.petrolpump.exception.ConfigurationException;

import java.util.Objects;

/**
 * Settings for the embedded HTTP server.
 *
 * @param host                 interface to bind, e.g. {@code 0.0.0.0} for all interfaces
 * @param port                 TCP port; {@code 0} lets the OS choose a free port
 * @param executorType         platform thread pool or virtual threads
 * @param threadPoolSize       worker threads (platform executor only)
 * @param queueCapacity        requests waiting for a worker before back-pressure (platform only)
 * @param backlog              pending-connection queue length; {@code 0} = OS default
 * @param shutdownGraceSeconds seconds in-flight requests get to finish on shutdown
 */
public record ServerConfig(String host,
                           int port,
                           ExecutorType executorType,
                           int threadPoolSize,
                           int queueCapacity,
                           int backlog,
                           int shutdownGraceSeconds) {

    public static final int MAX_PORT = 65_535;
    public static final int MAX_THREAD_POOL_SIZE = 512;
    public static final int MAX_QUEUE_CAPACITY = 10_000;
    public static final int MAX_SHUTDOWN_GRACE_SECONDS = 60;

    public ServerConfig {
        if (host == null || host.isBlank()) {
            throw new ConfigurationException("server.host must not be blank");
        }
        Objects.requireNonNull(executorType, "executorType");
        requireInRange("server.port", port, 0, MAX_PORT);
        requireInRange("server.thread-pool-size", threadPoolSize, 1, MAX_THREAD_POOL_SIZE);
        requireInRange("server.queue-capacity", queueCapacity, 1, MAX_QUEUE_CAPACITY);
        requireInRange("server.backlog", backlog, 0, Integer.MAX_VALUE);
        requireInRange("server.shutdown-grace-seconds", shutdownGraceSeconds, 0, MAX_SHUTDOWN_GRACE_SECONDS);
    }

    public static ServerConfig from(ApplicationProperties properties) {
        return new ServerConfig(
                properties.getString("server.host", "0.0.0.0"),
                properties.getInt("server.port", 8080),
                ExecutorType.fromValue(properties.getString("server.executor", "platform")),
                properties.getInt("server.thread-pool-size", 16),
                properties.getInt("server.queue-capacity", 100),
                properties.getInt("server.backlog", 0),
                properties.getInt("server.shutdown-grace-seconds", 5));
    }

    private static void requireInRange(String key, int value, int min, int max) {
        if (value < min || value > max) {
            throw new ConfigurationException(
                    key + " must be between " + min + " and " + max + " but was " + value);
        }
    }
}
