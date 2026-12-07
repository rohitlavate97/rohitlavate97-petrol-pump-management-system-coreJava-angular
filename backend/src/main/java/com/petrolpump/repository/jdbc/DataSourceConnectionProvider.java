package com.petrolpump.repository.jdbc;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/** Non-transactional provider: one pooled connection per statement, returned by {@code close()}. */
public final class DataSourceConnectionProvider implements ConnectionProvider {

    private final DataSource dataSource;

    public DataSourceConnectionProvider(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    @Override
    public Connection acquire() throws SQLException {
        return dataSource.getConnection();
    }

    /** For a pooled connection, {@code close()} returns it to the pool. */
    @Override
    public void release(Connection connection) throws SQLException {
        connection.close();
    }
}
