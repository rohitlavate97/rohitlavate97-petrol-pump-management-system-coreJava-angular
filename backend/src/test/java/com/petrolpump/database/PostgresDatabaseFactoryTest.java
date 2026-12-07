package com.petrolpump.database;

import com.petrolpump.config.DatabaseConfig;
import com.petrolpump.exception.DatabaseStartupException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class PostgresDatabaseFactoryTest {

    private final AtomicInteger migrations = new AtomicInteger();
    private final AtomicInteger closes = new AtomicInteger();
    private final DataSource dataSource = mock(DataSource.class);
    private final Database database = new Database(dataSource, closes::incrementAndGet);

    private static DatabaseConfig config(boolean migrate) {
        return new DatabaseConfig("jdbc:postgresql://localhost:5432/ppms", "ppms", "secret-password",
                10, 2, Duration.ofSeconds(5), migrate);
    }

    @Test
    @DisplayName("opens the pool, then migrates the same data source")
    void opensAndMigrates() {
        PostgresDatabaseFactory factory = new PostgresDatabaseFactory(config -> database, ds -> {
            assertSame(dataSource, ds);
            return migrations.incrementAndGet();
        });

        assertSame(database, factory.open(config(true)));
        assertEquals(1, migrations.get());
        assertEquals(0, closes.get());
    }

    @Test
    @DisplayName("skips migrations when disabled")
    void migrationsDisabled() {
        new PostgresDatabaseFactory(config -> database, ds -> migrations.incrementAndGet()).open(config(false));

        assertEquals(0, migrations.get());
    }

    @Test
    @DisplayName("unreachable database: actionable message, cause kept, password never shown")
    void unreachable() {
        RuntimeException refused = new RuntimeException("Connection to localhost:5432 refused");
        PostgresDatabaseFactory factory = new PostgresDatabaseFactory(config -> {
            throw refused;
        }, ds -> 0);

        DatabaseStartupException e = assertThrows(DatabaseStartupException.class, () -> factory.open(config(true)));

        assertTrue(e.getMessage().contains("jdbc:postgresql://localhost:5432/ppms"));
        assertTrue(e.getMessage().contains("docker compose up -d"));
        assertTrue(e.getMessage().contains("refused"));
        assertFalse(e.getMessage().contains("secret-password"));
        assertSame(refused, e.getCause());
    }

    @Test
    @DisplayName("failed migration closes the pool before propagating")
    void migrationFailureClosesPool() {
        PostgresDatabaseFactory factory = new PostgresDatabaseFactory(config -> database, ds -> {
            throw new IllegalStateException("Validate failed: checksum mismatch for V1");
        });

        DatabaseStartupException e = assertThrows(DatabaseStartupException.class, () -> factory.open(config(true)));

        assertEquals(1, closes.get());
        assertTrue(e.getMessage().contains("checksum mismatch"));
    }

    @Test
    @DisplayName("a close failure after a failed migration is kept as suppressed")
    void closeFailureSuppressed() {
        Database unclosable = new Database(dataSource, () -> {
            throw new java.io.IOException("pool stuck");
        });
        PostgresDatabaseFactory factory = new PostgresDatabaseFactory(config -> unclosable, ds -> {
            throw new IllegalStateException("migration failed");
        });

        DatabaseStartupException e = assertThrows(DatabaseStartupException.class, () -> factory.open(config(true)));

        assertEquals(1, e.getCause().getSuppressed().length);
        assertEquals("Failed to close the database", e.getCause().getSuppressed()[0].getMessage());
    }

    @Test
    @DisplayName("default factory: nothing listening on the port fails fast with DatabaseStartupException")
    void defaultFactoryUnreachable() {
        // Port 1 on localhost: connection refused immediately. 250 ms is HikariCP's minimum timeout.
        DatabaseConfig unreachable = new DatabaseConfig("jdbc:postgresql://127.0.0.1:1/ppms", "ppms", "pw",
                2, 0, Duration.ofMillis(250), true);
        long start = System.nanoTime();

        assertThrows(DatabaseStartupException.class, () -> new PostgresDatabaseFactory().open(unreachable));

        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 10, "must fail fast");
    }
}
