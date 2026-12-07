package com.petrolpump.config;

import com.petrolpump.exception.ConfigurationException;

import java.time.Duration;
import java.util.Objects;

/**
 * PostgreSQL connection settings.
 *
 * @param url              JDBC URL, e.g. {@code jdbc:postgresql://localhost:5432/ppms}
 * @param username         database user
 * @param password         database password; required, normally from {@code PPMS_DB_PASSWORD}
 * @param maximumPoolSize  upper bound of pooled connections; keep it at or below the HTTP
 *                         worker count (each worker holds at most one connection)
 * @param minimumIdle      connections kept open while idle
 * @param connectionTimeout how long a caller waits for a free connection before failing
 * @param migrateOnStartup run Flyway migrations when the application starts
 */
public record DatabaseConfig(String url,
                             String username,
                             String password,
                             int maximumPoolSize,
                             int minimumIdle,
                             Duration connectionTimeout,
                             boolean migrateOnStartup) {

    public static final String URL_PREFIX = "jdbc:postgresql://";
    public static final int MAX_POOL_SIZE = 100;
    /** HikariCP rejects connection timeouts below 250 ms. */
    public static final Duration MIN_CONNECTION_TIMEOUT = Duration.ofMillis(250);
    public static final Duration MAX_CONNECTION_TIMEOUT = Duration.ofSeconds(60);

    public DatabaseConfig {
        if (url == null || !url.startsWith(URL_PREFIX)) {
            throw new ConfigurationException("db.url must start with " + URL_PREFIX);
        }
        if (username == null || username.isBlank()) {
            throw new ConfigurationException("db.username must not be blank");
        }
        if (password == null || password.isBlank()) {
            throw new ConfigurationException("db.password is required: set the PPMS_DB_PASSWORD environment variable");
        }
        if (maximumPoolSize < 1 || maximumPoolSize > MAX_POOL_SIZE) {
            throw new ConfigurationException("db.pool.maximum-size must be between 1 and " + MAX_POOL_SIZE);
        }
        if (minimumIdle < 0 || minimumIdle > maximumPoolSize) {
            throw new ConfigurationException("db.pool.minimum-idle must be between 0 and db.pool.maximum-size");
        }
        Objects.requireNonNull(connectionTimeout, "connectionTimeout");
        if (connectionTimeout.compareTo(MIN_CONNECTION_TIMEOUT) < 0 || connectionTimeout.compareTo(MAX_CONNECTION_TIMEOUT) > 0) {
            throw new ConfigurationException("db.connection-timeout-ms must be between 250 and 60000");
        }
    }

    public static DatabaseConfig from(ApplicationProperties properties) {
        return new DatabaseConfig(
                properties.getString("db.url", null),
                properties.getString("db.username", null),
                properties.getString("db.password", null),
                properties.getInt("db.pool.maximum-size", 10),
                properties.getInt("db.pool.minimum-idle", 2),
                Duration.ofMillis(properties.getLong("db.connection-timeout-ms", 5000)),
                properties.getBoolean("db.migrate-on-startup", true));
    }

    /**
     * Overridden because a record's generated {@code toString()} prints every component -
     * including the password - and configuration objects end up in startup logs.
     */
    @Override
    public String toString() {
        return "DatabaseConfig[url=" + url + ", username=" + username + ", password=****"
                + ", maximumPoolSize=" + maximumPoolSize + ", minimumIdle=" + minimumIdle
                + ", connectionTimeout=" + connectionTimeout.toMillis() + "ms"
                + ", migrateOnStartup=" + migrateOnStartup + "]";
    }
}
