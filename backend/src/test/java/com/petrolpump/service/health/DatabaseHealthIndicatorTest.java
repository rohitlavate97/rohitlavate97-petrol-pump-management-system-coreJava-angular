package com.petrolpump.service.health;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** java.sql.DataSource and Connection are interfaces: Mockito replaces the database entirely. */
class DatabaseHealthIndicatorTest {

    private DataSource dataSource;
    private Connection connection;
    private DatabaseHealthIndicator indicator;

    @BeforeEach
    void setUp() throws SQLException {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        indicator = new DatabaseHealthIndicator(dataSource);
    }

    @Test
    @DisplayName("UP for a valid connection, which is returned to the pool")
    void up() throws SQLException {
        when(connection.isValid(DatabaseHealthIndicator.VALIDATION_TIMEOUT_SECONDS)).thenReturn(true);

        assertEquals(HealthCheckResult.up("database", "Connection valid"), indicator.check());
        verify(connection).close();
    }

    @Test
    @DisplayName("DOWN for an invalid connection, which is still returned to the pool")
    void invalid() throws SQLException {
        when(connection.isValid(DatabaseHealthIndicator.VALIDATION_TIMEOUT_SECONDS)).thenReturn(false);

        assertEquals(HealthCheckResult.down("database", "Connection not valid"), indicator.check());
        verify(connection).close();
    }

    @Test
    @DisplayName("DOWN with a fixed message when no connection can be obtained")
    void unreachable() throws SQLException {
        when(dataSource.getConnection()).thenThrow(
                new SQLException("Connection to db-prod-7.internal:5432 refused for user ppms_admin"));

        HealthCheckResult result = indicator.check();

        assertEquals(HealthCheckResult.down("database", "Database unreachable"), result);
    }

    @Test
    @DisplayName("DOWN when validation itself throws, and the connection is still closed")
    void validationThrows() throws SQLException {
        when(connection.isValid(DatabaseHealthIndicator.VALIDATION_TIMEOUT_SECONDS))
                .thenThrow(new SQLException("I/O error"));

        assertEquals("DOWN", indicator.check().status().name());
        verify(connection).close();
    }
}
