package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Database factories for tests that build the full application without PostgreSQL. */
public final class TestDatabases {

    private TestDatabases() {
    }

    /** A factory whose database hands out valid (mocked) connections and counts closes. */
    public static final class Healthy implements DatabaseFactory {
        private final AtomicInteger closes = new AtomicInteger();

        @Override
        public Database open(DatabaseConfig config) {
            try {
                DataSource dataSource = mock(DataSource.class);
                Connection connection = mock(Connection.class);
                when(dataSource.getConnection()).thenReturn(connection);
                when(connection.isValid(2)).thenReturn(true);
                return new Database(dataSource, closes::incrementAndGet);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }

        public int closes() {
            return closes.get();
        }
    }

    public static Healthy healthy() {
        return new Healthy();
    }

    /**
     * Configuration for the opt-in PostgreSQL integration tests: {@code PPMS_TEST_DB_URL}, with
     * user and password defaulting to the Docker Compose values.
     */
    public static DatabaseConfig postgresFromEnvironment() {
        return new DatabaseConfig(
                System.getenv("PPMS_TEST_DB_URL"),
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_USERNAME"), "ppms"),
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_PASSWORD"), "ppms_dev_password"),
                4, 1, Duration.ofSeconds(5), true);
    }
}
