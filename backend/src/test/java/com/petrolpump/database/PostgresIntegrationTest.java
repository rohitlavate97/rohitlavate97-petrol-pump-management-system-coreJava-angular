package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;
import com.petrolpump.exception.DatabaseStartupException;
import com.petrolpump.service.health.DatabaseHealthIndicator;
import com.petrolpump.service.health.HealthCheckResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs against a real PostgreSQL - only when {@code PPMS_TEST_DB_URL} is set, otherwise skipped,
 * so {@code mvn test} works on any machine. With Docker Compose running:
 *
 * <pre>
 * PPMS_TEST_DB_URL=jdbc:postgresql://localhost:5432/ppms_test mvn test        (bash)
 * $env:PPMS_TEST_DB_URL="jdbc:postgresql://localhost:5432/ppms_test"; mvn test (PowerShell)
 * </pre>
 *
 * Username and password default to the Docker Compose values ({@code PPMS_TEST_DB_USERNAME},
 * {@code PPMS_TEST_DB_PASSWORD} override them).
 */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class PostgresIntegrationTest {

    private Database database;

    static DatabaseConfig testConfig() {
        return new DatabaseConfig(
                System.getenv("PPMS_TEST_DB_URL"),
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_USERNAME"), "ppms"),
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_PASSWORD"), "ppms_dev_password"),
                4, 1, Duration.ofSeconds(5), true);
    }

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(testConfig());
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    @Test
    @DisplayName("migrations ran: V1 is recorded in flyway_schema_history")
    void baselineApplied() throws SQLException {
        try (Connection connection = database.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT success FROM flyway_schema_history WHERE version = ?")) {
            statement.setString(1, "1");
            try (ResultSet rows = statement.executeQuery()) {
                assertTrue(rows.next(), "V1 must be recorded");
                assertTrue(rows.getBoolean("success"));
            }
        }
    }

    @Test
    @DisplayName("btree_gist extension is installed")
    void extensionInstalled() throws SQLException {
        try (Connection connection = database.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT count(*) FROM pg_extension WHERE extname = ?")) {
            statement.setString(1, "btree_gist");
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                assertEquals(1, rows.getInt(1));
            }
        }
    }

    @Test
    @DisplayName("migrating again is a no-op")
    void idempotentMigration() {
        assertEquals(0, FlywayMigrator.migrate(database.dataSource()));
    }

    @Test
    @DisplayName("health indicator reports UP against the real database")
    void healthUp() {
        HealthCheckResult result = new DatabaseHealthIndicator(database.dataSource()).check();

        assertEquals(HealthCheckResult.up("database", "Connection valid"), result);
    }

    @Test
    @DisplayName("wrong password fails startup with an actionable message")
    void wrongPassword() {
        DatabaseConfig base = testConfig();
        DatabaseConfig wrong = new DatabaseConfig(base.url(), base.username(), "definitely-wrong-password",
                2, 0, Duration.ofSeconds(2), false);

        DatabaseStartupException e = assertThrows(DatabaseStartupException.class,
                () -> new PostgresDatabaseFactory().open(wrong));

        assertTrue(e.getMessage().contains("PPMS_DB_PASSWORD"));
    }
}
