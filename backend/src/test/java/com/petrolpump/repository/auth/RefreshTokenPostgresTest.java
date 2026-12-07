package com.petrolpump.repository.auth;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.entity.RefreshToken;
import com.petrolpump.entity.User;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.user.JdbcUserRepository;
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
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Refresh-token storage and the single-use guarantee against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class RefreshTokenPostgresTest {

    private static final Instant NOW = Instant.parse("2026-11-25T04:30:00.123456Z");

    private Database database;
    private JdbcTemplate jdbc;
    private TransactionManager transactions;
    private JdbcRefreshTokenRepository tokens;
    private long userId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
        tokens = new JdbcRefreshTokenRepository(jdbc);
        userId = new JdbcUserRepository(jdbc, transactions, Clock.fixed(NOW, ZoneOffset.UTC))
                .save(new User("asha.k", "asha@example.in", "$2a$04$hash", "Asha")).id();
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
            database.close();
        }
    }

    private RefreshTokenRepository.NewRefreshToken token(UUID family, String hash) {
        return new RefreshTokenRepository.NewRefreshToken(userId, hash, family, NOW.plusSeconds(3600),
                "x".repeat(400), "203.0.113.9", NOW);
    }

    @Test
    @DisplayName("insert, find, rotate and family revocation round-trip; long user agents are truncated")
    void roundTrip() {
        UUID family = UUID.randomUUID();
        long first = tokens.insert(token(family, "a".repeat(64)));

        long second = transactions.inTransaction(() -> tokens.rotate(first, token(family, "b".repeat(64)), NOW).orElseThrow());

        RefreshToken rotated = tokens.findByHash("a".repeat(64)).orElseThrow();
        assertEquals(family, rotated.familyId());
        assertEquals(NOW, rotated.revokedAt());
        assertEquals(second, rotated.replacedById());
        assertEquals(1, tokens.revokeFamily(family, NOW));
        assertEquals(255L, jdbc.queryForLong("SELECT max(length(user_agent)) FROM refresh_tokens"));
    }

    @Test
    @DisplayName("eight concurrent rotations in real transactions: exactly one wins, one successor stored")
    void concurrentRotation() throws Exception {
        UUID family = UUID.randomUUID();
        long id = tokens.insert(token(family, "c".repeat(64)));
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        int winners = 0;
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String hash = String.format("%064d", i);
                results.add(pool.submit(() -> {
                    start.await();
                    return transactions.inTransaction(() -> tokens.rotate(id, token(family, hash), NOW).isPresent());
                }));
            }
            start.countDown();
            for (Future<Boolean> result : results) {
                winners += result.get(30, TimeUnit.SECONDS) ? 1 : 0;
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, winners);
        assertEquals(2L, jdbc.queryForLong("SELECT count(*) FROM refresh_tokens WHERE family_id = ?", family),
                "the original and exactly one successor - losers stored nothing");
        assertTrue(tokens.findByHash("c".repeat(64)).orElseThrow().wasRotated());
    }
}
