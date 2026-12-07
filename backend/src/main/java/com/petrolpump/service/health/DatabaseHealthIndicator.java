package com.petrolpump.service.health;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/**
 * DOWN when no working connection can be obtained from the pool.
 *
 * <p>{@link Connection#isValid(int)} asks the driver to verify the connection with the server
 * (PostgreSQL's driver sends a lightweight query) within the timeout. The connection is borrowed
 * in try-with-resources, so it always goes back to the pool - a health check that leaked one
 * connection per probe would exhaust the pool within seconds of load-balancer polling.
 *
 * <p>Detail strings are fixed text: the health endpoint is public, and driver messages can
 * contain host names and user names.
 */
public final class DatabaseHealthIndicator implements HealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(DatabaseHealthIndicator.class);

    static final int VALIDATION_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;

    public DatabaseHealthIndicator(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    @Override
    public String name() {
        return "database";
    }

    @Override
    public HealthCheckResult check() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(VALIDATION_TIMEOUT_SECONDS)
                    ? HealthCheckResult.up(name(), "Connection valid")
                    : HealthCheckResult.down(name(), "Connection not valid");
        } catch (SQLException e) {
            log.warn("Database health check failed: {}", e.getMessage());
            return HealthCheckResult.down(name(), "Database unreachable");
        }
    }
}
