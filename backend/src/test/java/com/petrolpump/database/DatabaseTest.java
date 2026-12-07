package com.petrolpump.database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
