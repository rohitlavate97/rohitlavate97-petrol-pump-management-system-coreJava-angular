package com.petrolpump.repository.jdbc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DataSourceConnectionProviderTest {

    @Test
    @DisplayName("acquires from the data source and releases by closing (returning to the pool)")
    void acquireAndRelease() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        DataSourceConnectionProvider provider = new DataSourceConnectionProvider(dataSource);

        Connection acquired = provider.acquire();
        provider.release(acquired);

        assertSame(connection, acquired);
        verify(connection).close();
    }
}
