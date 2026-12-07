package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;
import com.petrolpump.exception.DatabaseStartupException;
import com.petrolpump.security.RolePermissions;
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
import java.util.Set;
import java.util.TreeSet;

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
        return TestDatabases.postgresFromEnvironment();
    }

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(testConfig());
    }

    @AfterEach
    void tearDown() {
        // setUp may have failed to connect: don't bury its error under a NullPointerException.
        if (database != null) {
            database.close();
        }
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

    @Test
    @DisplayName("the role_permissions rows seeded by the migrations equal RolePermissions")
    void seededRolePermissions() throws SQLException {
        Set<String> seeded = new TreeSet<>();
        try (Connection connection = database.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT r.code AS role_code, p.code AS permission_code
                       FROM role_permissions rp
                       JOIN roles r ON r.id = rp.role_id
                       JOIN permissions p ON p.id = rp.permission_id""");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                seeded.add(rows.getString("role_code") + "->" + rows.getString("permission_code"));
            }
        }
        Set<String> expected = new TreeSet<>();
        RolePermissions.all().forEach((role, permissions) ->
                permissions.forEach(permission -> expected.add(role + "->" + permission)));

        assertEquals(expected, seeded);
    }
}
