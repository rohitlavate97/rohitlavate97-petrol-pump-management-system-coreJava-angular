package com.petrolpump.repository.jdbc;

import com.petrolpump.exception.DataAccessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Programmatic transactions - what {@code @Transactional} does in Spring, written out.
 *
 * <pre>{@code
 * Sale sale = transactions.inTransaction(() -> {
 *     FuelTank tank = tankRepository.lockById(tankId);   // SELECT ... FOR UPDATE
 *     tank.dispense(litres);
 *     tankRepository.save(tank);
 *     return saleRepository.save(newSale);               // all or nothing
 * });
 * }</pre>
 *
 * <h2>How it works</h2>
 * A transaction belongs to one connection, so the manager borrows a connection, turns off
 * auto-commit, and stores it in a {@link ThreadLocal} for the duration of the callback. It also
 * implements {@link ConnectionProvider}: {@link JdbcTemplate} asks it for connections, and gets
 * the thread's transactional connection while one is active (and "release" is then a no-op).
 * Repositories therefore join transactions without any change to their code.
 *
 * <ul>
 *   <li>Success: commit. Any {@code RuntimeException} or {@code Error}: roll back and rethrow.</li>
 *   <li>Nested calls join the outer transaction. If a nested call fails, the whole transaction
 *       becomes rollback-only: even if the caller catches the exception, the outer call rolls
 *       back and reports it instead of committing half the work.</li>
 *   <li>Afterwards the connection's auto-commit and isolation are restored and it is released.</li>
 * </ul>
 *
 * <p><b>Thread confinement:</b> work submitted to another thread inside the callback is not part
 * of the transaction - it would use its own connection.
 */
public final class TransactionManager implements ConnectionProvider, TransactionOperations {

    private static final Logger log = LoggerFactory.getLogger(TransactionManager.class);

    /** SQL isolation levels supported by PostgreSQL (READ UNCOMMITTED behaves as READ COMMITTED there). */
    public enum Isolation {
        READ_COMMITTED(Connection.TRANSACTION_READ_COMMITTED),
        REPEATABLE_READ(Connection.TRANSACTION_REPEATABLE_READ),
        SERIALIZABLE(Connection.TRANSACTION_SERIALIZABLE);

        private final int jdbcLevel;

        Isolation(int jdbcLevel) {
            this.jdbcLevel = jdbcLevel;
        }

        int jdbcLevel() {
            return jdbcLevel;
        }
    }

    /** State of the thread's active transaction. Only ever touched by its own thread. */
    private static final class ActiveTransaction {
        final Connection connection;
        final Isolation isolation;
        boolean rollbackOnly;

        ActiveTransaction(Connection connection, Isolation isolation) {
            this.connection = connection;
            this.isolation = isolation;
        }
    }

    private final DataSource dataSource;
    private final ThreadLocal<ActiveTransaction> current = new ThreadLocal<>();

    public TransactionManager(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    /** Runs {@code work} in a READ COMMITTED transaction (PostgreSQL's default) and returns its result. */
    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return inTransaction(Isolation.READ_COMMITTED, work);
    }

    /**
     * Runs {@code work} in a transaction with the given isolation, or joins the thread's active one.
     *
     * @throws IllegalStateException if a nested call asks for stricter isolation than the active
     *         transaction has (isolation can't change once a transaction has started)
     */
    @Override
    public <T> T inTransaction(Isolation isolation, Supplier<T> work) {
        Objects.requireNonNull(isolation, "isolation");
        Objects.requireNonNull(work, "work");
        ActiveTransaction active = current.get();
        return active != null ? joinExisting(active, isolation, work) : runNew(isolation, work);
    }

    /**
     * Void variant. A different name, not an overload: with {@code inTransaction(Runnable)} next to
     * {@code inTransaction(Supplier)}, a lambda such as {@code () -> repository.save(x)} fits both
     * and the call would not compile (ambiguous method reference).
     */
    @Override
    public void runInTransaction(Runnable work) {
        Objects.requireNonNull(work, "work");
        inTransaction(() -> {
            work.run();
            return null;
        });
    }

    /** Whether the calling thread is inside a transaction. */
    public boolean isActive() {
        return current.get() != null;
    }

    private <T> T joinExisting(ActiveTransaction active, Isolation requested, Supplier<T> work) {
        if (requested.jdbcLevel() > active.isolation.jdbcLevel()) {
            throw new IllegalStateException("Cannot raise isolation to " + requested
                    + " inside a running " + active.isolation + " transaction");
        }
        try {
            return work.get();
        } catch (RuntimeException | Error e) {
            active.rollbackOnly = true;
            throw e;
        }
    }

    private <T> T runNew(Isolation isolation, Supplier<T> work) {
        Connection connection;
        try {
            connection = dataSource.getConnection();
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("Starting a transaction", e);
        }

        boolean previousAutoCommit = true;
        int previousIsolation = Connection.TRANSACTION_READ_COMMITTED;
        try {
            previousAutoCommit = connection.getAutoCommit();
            previousIsolation = connection.getTransactionIsolation();
            if (previousIsolation != isolation.jdbcLevel()) {
                connection.setTransactionIsolation(isolation.jdbcLevel());
            }
            connection.setAutoCommit(false);
        } catch (SQLException e) {
            closeQuietly(connection, null);
            throw SqlExceptionTranslator.translate("Starting a transaction", e);
        }

        ActiveTransaction active = new ActiveTransaction(connection, isolation);
        current.set(active);
        // Set once commit or rollback has been done, so the catch block never rolls back twice -
        // tracked explicitly rather than guessed from the exception type.
        boolean finished = false;
        try {
            T result = work.get();
            if (active.rollbackOnly) {
                rollback(connection, null);
                finished = true;
                throw new DataAccessException("Transaction rolled back: a nested call failed and was marked "
                        + "rollback-only, so its partial work cannot be committed", null);
            }
            commit(connection);
            finished = true;
            return result;
        } catch (RuntimeException | Error e) {
            if (!finished) {
                rollback(connection, e);
            }
            throw e;
        } finally {
            // Always: forget the transaction, restore the connection's settings, give it back.
            current.remove();
            restore(connection, previousAutoCommit, previousIsolation);
            closeQuietly(connection, null);
        }
    }

    /** A failed commit is translated (e.g. serialization failure → transient); the caller rolls back. */
    private static void commit(Connection connection) {
        try {
            connection.commit();
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("Committing a transaction", e);
        }
    }

    private static void rollback(Connection connection, Throwable cause) {
        try {
            connection.rollback();
        } catch (SQLException e) {
            if (cause != null) {
                cause.addSuppressed(e);
            } else {
                log.warn("Rollback failed", e);
            }
        }
    }

    private static void restore(Connection connection, boolean autoCommit, int isolation) {
        try {
            connection.setAutoCommit(autoCommit);
            if (connection.getTransactionIsolation() != isolation) {
                connection.setTransactionIsolation(isolation);
            }
        } catch (SQLException e) {
            // A broken connection: the pool will discard it when it is returned.
            log.warn("Could not restore connection settings after a transaction: {}", e.getMessage());
        }
    }

    private static void closeQuietly(Connection connection, Throwable cause) {
        try {
            connection.close();
        } catch (SQLException e) {
            if (cause != null) {
                cause.addSuppressed(e);
            } else {
                log.warn("Could not release a connection: {}", e.getMessage());
            }
        }
    }

    // ---------------------------------------------------------------- ConnectionProvider

    /** The thread's transactional connection if a transaction is active, else a fresh pooled one. */
    @Override
    public Connection acquire() throws SQLException {
        ActiveTransaction active = current.get();
        return active != null ? active.connection : dataSource.getConnection();
    }

    /** A no-op for the transactional connection (released at commit/rollback); closes others. */
    @Override
    public void release(Connection connection) throws SQLException {
        ActiveTransaction active = current.get();
        if (active == null || active.connection != connection) {
            connection.close();
        }
    }
}
