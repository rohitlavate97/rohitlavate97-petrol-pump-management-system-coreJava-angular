package com.petrolpump.repository.user;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.entity.User;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The atomic UPDATE ... RETURNING login counters against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class LoginCountersPostgresTest {

    private static final Instant NOW = Instant.parse("2026-11-24T04:30:00.123456Z");
    private static final Instant LOCK_END = NOW.plusSeconds(900);

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcUserRepository users;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
        users = new JdbcUserRepository(jdbc, transactions, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
            database.close();
        }
    }

    private long newUser() {
        return users.save(new User("asha.k", "asha@example.in", "$2a$04$hash", "Asha")).id();
    }

    @Test
    @DisplayName("counts, locks at the threshold, restarts the count; success clears everything")
    void sequence() {
        long id = newUser();

        assertEquals(new UserRepository.FailedLogin(1, null), users.recordFailedLogin(id, 3, LOCK_END));
        assertEquals(new UserRepository.FailedLogin(2, null), users.recordFailedLogin(id, 3, LOCK_END));
        assertEquals(new UserRepository.FailedLogin(0, LOCK_END), users.recordFailedLogin(id, 3, LOCK_END));
        assertEquals(LOCK_END, users.findById(id).orElseThrow().lockedUntil());

        users.recordSuccessfulLogin(id, NOW);

        User user = users.findById(id).orElseThrow();
        assertEquals(0, user.failedLoginAttempts());
        assertNull(user.lockedUntil());
        assertEquals(NOW, user.lastLoginAt());
    }

    @Test
    @DisplayName("concurrent failed logins are all counted by the single UPDATE")
    void concurrent() throws Exception {
        long id = newUser();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    users.recordFailedLogin(id, 100, LOCK_END);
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

        assertEquals(threads, users.findById(id).orElseThrow().failedLoginAttempts());
    }
}
