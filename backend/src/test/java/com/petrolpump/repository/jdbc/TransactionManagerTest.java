package com.petrolpump.repository.jdbc;

import com.petrolpump.exception.DataAccessException;
import com.petrolpump.exception.TransientDataAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransactionManagerTest {

    private DataSource dataSource;
    private Connection connection;
    private TransactionManager transactions;

    @BeforeEach
    void setUp() throws SQLException {
        dataSource = mock(DataSource.class);
        connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        transactions = new TransactionManager(dataSource);
    }

    @Test
    @DisplayName("success: auto-commit off, commit, settings restored, connection released")
    void commitOnSuccess() throws SQLException {
        String result = transactions.inTransaction(() -> "sale #1");

        assertEquals("sale #1", result);
        verify(connection).setAutoCommit(false);
        verify(connection).commit();
        verify(connection, never()).rollback();
        verify(connection).setAutoCommit(true);
        verify(connection).close();
    }

    @Test
    @DisplayName("failure: rollback, the same exception rethrown, connection released")
    void rollbackOnFailure() throws SQLException {
        IllegalStateException insufficientStock = new IllegalStateException("insufficient stock");

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> transactions.inTransaction(() -> {
            throw insufficientStock;
        }));

        assertSame(insufficientStock, thrown);
        verify(connection).rollback();
        verify(connection, never()).commit();
        verify(connection).close();
    }

    @Test
    @DisplayName("JdbcTemplate statements inside the transaction share its connection")
    void templateJoinsTransaction() throws SQLException {
        transactions.runInTransaction(() -> {
            try {
                Connection first = transactions.acquire();
                transactions.release(first);
                Connection second = transactions.acquire();
                transactions.release(second);

                assertSame(connection, first);
                assertSame(connection, second);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        });

        verify(dataSource, times(1)).getConnection();
        verify(connection, times(1)).close();   // released once, at the end of the transaction
    }

    @Test
    @DisplayName("outside a transaction each acquire gets a pooled connection that release closes")
    void outsideTransaction() throws SQLException {
        Connection acquired = transactions.acquire();
        transactions.release(acquired);

        assertSame(connection, acquired);
        verify(connection).close();
        assertFalse(transactions.isActive());
    }

    @Test
    @DisplayName("nested calls join the outer transaction: one connection, one commit")
    void nestedJoins() throws SQLException {
        int total = transactions.inTransaction(() -> transactions.inTransaction(() -> 40) + 2);

        assertEquals(42, total);
        verify(dataSource, times(1)).getConnection();
        verify(connection, times(1)).commit();
    }

    @Test
    @DisplayName("a failed nested call poisons the transaction even if the caller swallows the exception")
    void rollbackOnly() throws SQLException {
        DataAccessException e = assertThrows(DataAccessException.class, () -> transactions.inTransaction(() -> {
            try {
                transactions.inTransaction(() -> {
                    throw new IllegalStateException("nested failure");
                });
            } catch (IllegalStateException swallowed) {
                // caller decides to carry on - the transaction must not commit anyway
            }
            return "half the work";
        }));

        assertTrue(e.getMessage().contains("rollback-only"));
        verify(connection, never()).commit();
        verify(connection, times(1)).rollback();
    }

    @Test
    @DisplayName("rollback-only followed by another failure still rolls back exactly once")
    void rollbackOnlyThenOuterFailure() throws SQLException {
        assertThrows(DataAccessException.class, () -> transactions.inTransaction(() -> {
            try {
                transactions.inTransaction(() -> {
                    throw new IllegalStateException("nested failure");
                });
            } catch (IllegalStateException swallowed) {
                // ignored
            }
            throw new DataAccessException("outer failure", null);
        }));

        verify(connection, times(1)).rollback();
        verify(connection, never()).commit();
    }

    @Test
    @DisplayName("isolation is applied and restored; a nested call cannot raise it")
    void isolation() throws SQLException {
        transactions.inTransaction(TransactionManager.Isolation.REPEATABLE_READ, () -> {
            assertThrows(IllegalStateException.class,
                    () -> transactions.inTransaction(TransactionManager.Isolation.SERIALIZABLE, () -> null));
            return transactions.inTransaction(TransactionManager.Isolation.READ_COMMITTED, () -> null);   // weaker: joins
        });

        verify(connection).setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
    }

    @Test
    @DisplayName("a commit failure is translated and the transaction rolled back")
    void commitFailure() throws SQLException {
        doThrow(new SQLException("could not serialize access due to concurrent update", "40001")).when(connection).commit();

        assertThrows(TransientDataAccessException.class, () -> transactions.inTransaction(() -> "x"));

        verify(connection).rollback();
        verify(connection).close();
    }

    @Test
    @DisplayName("the transaction is bound to its thread only, and cleared afterwards")
    void threadConfinement() throws Exception {
        AtomicBoolean seenByOtherThread = new AtomicBoolean(true);

        transactions.runInTransaction(() -> {
            assertTrue(transactions.isActive());
            Thread other = new Thread(() -> seenByOtherThread.set(transactions.isActive()));
            other.start();
            try {
                other.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        assertFalse(seenByOtherThread.get());
        assertFalse(transactions.isActive());
        assertThrows(IllegalStateException.class, () -> transactions.runInTransaction(() -> {
            throw new IllegalStateException("x");
        }));
        assertFalse(transactions.isActive(), "ThreadLocal must be cleared after a failure too");
    }

    @Test
    @DisplayName("a connection that cannot be obtained is a translated failure; the work never runs")
    void noConnection() throws SQLException {
        when(dataSource.getConnection()).thenThrow(new SQLException("pool exhausted", "08001"));
        AtomicBoolean ran = new AtomicBoolean();

        assertThrows(TransientDataAccessException.class, () -> transactions.runInTransaction(() -> ran.set(true)));

        assertFalse(ran.get());
    }
}
