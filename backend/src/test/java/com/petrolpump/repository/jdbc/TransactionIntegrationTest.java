package com.petrolpump.repository.jdbc;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Transactions and paging against real PostgreSQL (opt-in, see PostgresIntegrationTest). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class TransactionIntegrationTest {

    private static final SortFields SORT = SortFields.builder()
            .allow("code", "code")
            .defaultSort(Sort.by(Sort.Order.asc("code")))
            .build();

    private Database database;
    private TransactionManager transactions;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        jdbc.update("DROP TABLE IF EXISTS tx_it_tanks");
        jdbc.update("""
                CREATE TABLE tx_it_tanks (
                    id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    code  VARCHAR(20)    NOT NULL UNIQUE,
                    stock NUMERIC(12, 3) NOT NULL CHECK (stock >= 0)
                )""");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            jdbc.update("DROP TABLE IF EXISTS tx_it_tanks");
            database.close();
        }
    }

    private long count() {
        return jdbc.queryForLong("SELECT count(*) FROM tx_it_tanks");
    }

    private long insert(String code, String stock) {
        return jdbc.insertAndReturnId("INSERT INTO tx_it_tanks (code, stock) VALUES (?, ?)", code, new BigDecimal(stock));
    }

    @Test
    @DisplayName("committed work is visible; work from a failed transaction is not")
    void commitAndRollback() {
        transactions.runInTransaction(() -> insert("T1", "100"));

        assertThrows(IllegalStateException.class, () -> transactions.runInTransaction(() -> {
            insert("T2", "100");
            throw new IllegalStateException("business rule failed after the insert");
        }));

        assertEquals(1L, count());
    }

    @Test
    @DisplayName("a constraint violation rolls back the earlier statements of the same transaction")
    void constraintRollsBackEverything() {
        assertThrows(DataIntegrityViolationException.class, () -> transactions.runInTransaction(() -> {
            insert("T1", "100");
            insert("T2", "-1");   // CHECK (stock >= 0)
        }));

        assertEquals(0L, count());
    }

    @Test
    @DisplayName("REPEATABLE READ keeps a stable snapshot; READ COMMITTED sees concurrent commits")
    void isolationLevels() throws Exception {
        insert("T1", "100");

        long[] repeatable = transactions.inTransaction(TransactionManager.Isolation.REPEATABLE_READ,
                () -> new long[] {count(), insertFromAnotherThreadThenCount("T2")});
        long[] readCommitted = transactions.inTransaction(TransactionManager.Isolation.READ_COMMITTED,
                () -> new long[] {count(), insertFromAnotherThreadThenCount("T3")});

        assertEquals(repeatable[0], repeatable[1], "snapshot must not change inside REPEATABLE READ");
        assertEquals(readCommitted[0] + 1, readCommitted[1], "READ COMMITTED sees the other thread's commit");
    }

    /** Commits a row on a different thread (so outside this transaction), then counts in this one. */
    private long insertFromAnotherThreadThenCount(String code) {
        Thread other = new Thread(() -> insert(code, "1"));
        other.start();
        try {
            other.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        return count();
    }

    @Test
    @DisplayName("SELECT ... FOR UPDATE prevents lost updates under concurrency")
    void selectForUpdate() throws Exception {
        long id = insert("T1", "100");
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    transactions.runInTransaction(() -> {
                        // Read-modify-write: without the row lock two threads could read 100, both
                        // write 99, and one litre would vanish from the books.
                        BigDecimal stock = jdbc.queryForObject("SELECT stock FROM tx_it_tanks WHERE id = ? FOR UPDATE",
                                (rs, row) -> rs.getBigDecimal("stock"), id);
                        jdbc.update("UPDATE tx_it_tanks SET stock = ? WHERE id = ?", stock.subtract(BigDecimal.ONE), id);
                    });
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        BigDecimal finalStock = jdbc.queryForObject("SELECT stock FROM tx_it_tanks WHERE id = ?",
                (rs, row) -> rs.getBigDecimal("stock"), id);
        assertEquals(0, new BigDecimal("90").compareTo(finalStock));
    }

    @Test
    @DisplayName("paging: sorted pages, derived total on the last page, counted total otherwise")
    void paging() {
        for (int i = 1; i <= 25; i++) {
            insert("T%02d".formatted(i), "1");
        }

        Page<String> first = jdbc.queryPage("SELECT code FROM tx_it_tanks WHERE stock > ?", "SELECT count(*) FROM tx_it_tanks WHERE stock > ?",
                (rs, row) -> rs.getString("code"), new PageRequest(0, 10, Sort.by(Sort.Order.desc("code"))), SORT, BigDecimal.ZERO);
        Page<String> last = jdbc.queryPage("SELECT code FROM tx_it_tanks WHERE stock > ?", "SELECT count(*) FROM tx_it_tanks WHERE stock > ?",
                (rs, row) -> rs.getString("code"), new PageRequest(2, 10, Sort.by(Sort.Order.desc("code"))), SORT, BigDecimal.ZERO);

        assertEquals("T25", first.content().get(0));
        assertEquals(25L, first.totalElements());
        assertEquals(List.of("T05", "T04", "T03", "T02", "T01"), last.content());
        assertEquals(25L, last.totalElements());
    }
}
