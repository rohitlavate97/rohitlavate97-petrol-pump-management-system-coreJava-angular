package com.petrolpump.database;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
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
        public Database open(com.petrolpump.config.DatabaseConfig config) {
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
}
