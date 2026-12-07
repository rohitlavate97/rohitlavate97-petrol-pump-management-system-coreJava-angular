package com.petrolpump.repository.auth;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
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
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Reset tokens and token cleanup against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class PasswordTokensPostgresTest {

    private static final Instant NOW = Instant.parse("2026-11-26T04:30:00.123456Z");

    private Database database;
    private JdbcTemplate jdbc;
    private TransactionManager transactions;
    private JdbcPasswordResetTokenRepository resetTokens;
    private JdbcRefreshTokenRepository refreshTokens;
    private long userId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
        resetTokens = new JdbcPasswordResetTokenRepository(jdbc);
        refreshTokens = new JdbcRefreshTokenRepository(jdbc);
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

    @Test
    @DisplayName("reset tokens: found while active, consumed once, invalidated per user, deleted after expiry")
    void resetTokens() {
        resetTokens.insert(userId, "a".repeat(64), NOW.plusSeconds(1800), NOW);
        resetTokens.insert(userId, "b".repeat(64), NOW.plusSeconds(1800), NOW);

        assertEquals(Optional.of(userId), resetTokens.findActiveUserId("a".repeat(64), NOW));
        assertEquals(true, resetTokens.consume("a".repeat(64), NOW));
        assertFalse(resetTokens.consume("a".repeat(64), NOW));
        assertFalse(resetTokens.consume("b".repeat(64), NOW.plusSeconds(1800)), "expired");
        assertEquals(1, resetTokens.invalidateForUser(userId, NOW));
        assertEquals(2, resetTokens.deleteExpired(NOW.plusSeconds(1801)));
    }

    @Test
    @DisplayName("eight concurrent consumptions of one reset token: exactly one succeeds")
    void concurrentConsume() throws Exception {
        resetTokens.insert(userId, "c".repeat(64), NOW.plusSeconds(1800), NOW);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        int winners = 0;
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return resetTokens.consume("c".repeat(64), NOW);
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
    }

    @Test
    @DisplayName("deleting expired refresh tokens works despite the replaced_by_id self-reference")
    void deleteRotatedChains() {
        UUID family = UUID.randomUUID();
        Instant expired = NOW.minusSeconds(60);
        long first = refreshTokens.insert(new RefreshTokenRepository.NewRefreshToken(userId, "d".repeat(64), family,
                expired, null, null, NOW));
        long second = transactions.inTransaction(() -> refreshTokens.rotate(first, new RefreshTokenRepository.NewRefreshToken(
                userId, "e".repeat(64), family, expired, null, null, NOW), NOW).orElseThrow());
        transactions.inTransaction(() -> refreshTokens.rotate(second, new RefreshTokenRepository.NewRefreshToken(
                userId, "f".repeat(64), family, NOW.plusSeconds(3600), null, null, NOW), NOW).orElseThrow());

        assertEquals(2, refreshTokens.deleteExpired(NOW));
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM refresh_tokens"));
        assertEquals(1, refreshTokens.revokeAllForUser(userId, NOW));
    }
}
