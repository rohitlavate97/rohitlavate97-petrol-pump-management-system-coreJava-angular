package com.petrolpump.database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class DatabaseTest {

    @Test
    @DisplayName("close delegates to the close action")
    void close() {
        AtomicInteger closes = new AtomicInteger();
        Database database = new Database(mock(DataSource.class), closes::incrementAndGet);

        database.close();

        assertEquals(1, closes.get());
    }

    @Test
    @DisplayName("close failures are wrapped; an interrupt is re-asserted")
    void closeFailures() {
        Database failing = new Database(mock(DataSource.class), () -> {
            throw new java.io.IOException("socket closed");
        });
        Database interrupted = new Database(mock(DataSource.class), () -> {
            throw new InterruptedException();
        });

        assertThrows(IllegalStateException.class, failing::close);
        assertThrows(IllegalStateException.class, interrupted::close);
        assertTrue(Thread.interrupted());   // reads and clears the flag the close re-asserted
    }

    @Test
    @DisplayName("the healthy test database answers queries with one row of ones and typed defaults")
    void healthyTestDatabase() throws Exception {
        Database database = TestDatabases.healthy().open(null);
        try (Connection connection = database.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT count(*) FROM users");
             ResultSet rows = statement.executeQuery()) {
            assertTrue(connection.isValid(1));
            assertTrue(rows.next());
            assertEquals(1L, rows.getLong(1));
            assertEquals((short) 0, rows.getShort(1));
            assertEquals(0f, rows.getFloat(1));
            assertFalse(rows.next());
        }
    }
}
