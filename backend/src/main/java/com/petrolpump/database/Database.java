package com.petrolpump.database;

import javax.sql.DataSource;
import java.util.Objects;

/**
 * An open database: the {@link DataSource} repositories use, plus how to release it.
 *
 * <p>{@code DataSource} itself is not {@code AutoCloseable} (a pool is, a plain driver data
 * source is not), so the close action travels alongside it. The application context registers
 * this handle with {@code manage(...)}, which closes the pool on shutdown.
 *
 * @param dataSource connection source for repositories
 * @param onClose    releases the pool; a no-op for test data sources
 */
public record Database(DataSource dataSource, AutoCloseable onClose) implements AutoCloseable {

    public Database {
        Objects.requireNonNull(dataSource, "dataSource");
        Objects.requireNonNull(onClose, "onClose");
    }

    /**
     * Closes the pool. Declared without {@code throws Exception}: the {@code AutoCloseable}
     * contract warns against letting {@code close()} throw {@code InterruptedException}
     * ({@code -Xlint:try} flags it), because try-with-resources would swallow the interrupt.
     * Failures are wrapped; an interrupt is re-asserted on the thread.
     */
    @Override
    public void close() {
        try {
            onClose.close();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while closing the database", e);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to close the database", e);
        }
    }

    @Override
    public String toString() {
        return "Database[" + dataSource.getClass().getSimpleName() + "]";
    }
}
