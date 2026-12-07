package com.petrolpump.service.fuel;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelPriceChange;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.fuel.JdbcFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Fuel categories and the price-history chain against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class FuelCategoryPostgresTest {

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcFuelCategoryRepository categories;
    private JdbcFuelPriceHistoryRepository history;
    private DefaultFuelCategoryService service;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        Clock clock = Clock.systemUTC();
        categories = new JdbcFuelCategoryRepository(jdbc, clock);
        history = new JdbcFuelPriceHistoryRepository(jdbc);
        service = new DefaultFuelCategoryService(categories, history, transactions,
                new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock), clock);
    }

    /** fuel_price_history.changed_by references users, so the tests act as a real (inserted) user. */
    private void clean() {
        jdbc.update("TRUNCATE fuel_price_history, fuel_categories RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    private long actorId() {
        return jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "admin", "admin@example.in", "$2a$04$hash", "Admin");
    }

    @Test
    @DisplayName("round trip with exact decimals; names unique ignoring case at the database level")
    void roundTripAndUniqueness() {
        FuelCategory saved = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.5")));

        assertEquals(new BigDecimal("105.50"), categories.findById(saved.id()).orElseThrow().pricePerLitre());
        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class,
                () -> categories.save(new FuelCategory("XP", "PETROL", null, BigDecimal.ONE)));
        assertEquals("fuel_categories_name_key", e.constraint());
        assertEquals(1L, categories.search(true, "pet", new PageRequest(0, 10, Sort.by(Sort.Order.asc("name")))).totalElements());
    }

    @Test
    @DisplayName("eight concurrent price changes leave an unbroken history chain (row lock)")
    void concurrentPriceChanges() throws Exception {
        AuthenticatedUser admin = new AuthenticatedUser(actorId(), "admin", Set.of(RoleCode.ADMIN));
        long id = service.create(admin, new FuelCategoryRequests.Create("PETROL", "Petrol", null, new BigDecimal("100.00")),
                RequestMetadata.none()).id();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 1; i <= threads; i++) {
                BigDecimal price = new BigDecimal("100.00").add(new BigDecimal(i));
                futures.add(pool.submit(() -> {
                    start.await();
                    return service.changePrice(admin, id, new FuelCategoryRequests.ChangePrice(price, "concurrent test"),
                            RequestMetadata.none());
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        List<FuelPriceChange> chain = new ArrayList<>(history.findByCategory(id, new PageRequest(0, 50,
                Sort.by(Sort.Order.desc("effectiveFrom")))).content());
        chain.sort((a, b) -> Long.compare(a.id(), b.id()));
        assertEquals(threads + 1, chain.size());
        assertNull(chain.get(0).oldPrice());
        for (int i = 1; i < chain.size(); i++) {
            assertEquals(0, chain.get(i - 1).newPrice().compareTo(chain.get(i).oldPrice()),
                    "entry " + i + " must replace the price entry " + (i - 1) + " set");
        }
        assertEquals(0, chain.get(chain.size() - 1).newPrice().compareTo(categories.findById(id).orElseThrow().pricePerLitre()));
    }
}
