package com.petrolpump.service.tank;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.LowStockTankResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.dto.tank.StockMovementResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stock adjustments, the ledger queries and the V8 constraints against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class StockMovementPostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();

    private Database database;
    private TransactionManager transactions;
    private JdbcTemplate jdbc;
    private Clock clock;
    private JdbcFuelCategoryRepository categories;
    private JdbcFuelTankRepository tanks;
    private JdbcStockLedgerRepository ledger;
    private DefaultFuelTankService tankService;
    private DefaultStockMovementService service;
    private AuthenticatedUser manager;
    private long petrolId;
    private long tankId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        categories = new JdbcFuelCategoryRepository(jdbc, clock);
        tanks = new JdbcFuelTankRepository(jdbc, clock);
        ledger = new JdbcStockLedgerRepository(jdbc);
        JdbcAuditLogger audit = new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock);
        tankService = new DefaultFuelTankService(tanks, ledger, categories, transactions, audit, clock);
        service = new DefaultStockMovementService(tanks, ledger, categories, transactions, audit, clock);
        long managerId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "asha.k", "asha@example.in", "$2a$04$hash", "Asha K");
        manager = new AuthenticatedUser(managerId, "asha.k", Set.of(RoleCode.MANAGER));
        petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        tankId = createTank("T1", "10000", "1000", "5000");
    }

    private long createTank(String number, String capacity, String threshold, String opening) {
        return tankService.create(manager, new FuelTankRequests.Create(number, petrolId, new BigDecimal(capacity),
                new BigDecimal(threshold), new BigDecimal(opening)), NONE).id();
    }

    private void clean() {
        jdbc.update("TRUNCATE tank_calibrations, fuel_stock_transactions, fuel_tanks, fuel_price_history, fuel_categories RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE audit_logs, users RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    private BigDecimal stock(long id) {
        return tanks.findById(id).orElseThrow().currentStockLitres();
    }

    private static StockMovementRequests.Adjust adjust(String direction, String litres) {
        return new StockMovementRequests.Adjust(direction, new BigDecimal(litres), "Dip difference at shift change");
    }

    @Test
    @DisplayName("200 concurrent gains and losses on one tank: no lost update, and the ledger's balances form one chain")
    void concurrentAdjustmentsNeverLoseAnUpdate() throws Exception {
        int threads = 8;
        int perThread = 25;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                boolean gains = t % 2 == 0;
                futures.add(pool.submit(() -> {
                    start.await();   // all threads race from the same moment
                    for (int i = 0; i < perThread; i++) {
                        service.adjust(manager, tankId, gains ? adjust("GAIN", "3.125") : adjust("LOSS", "1.250"), NONE);
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        // 4 threads x 25 x +3.125 and 4 threads x 25 x -1.250: +312.500 - 125.000
        BigDecimal expected = new BigDecimal("5187.500");
        assertEquals(0, expected.compareTo(stock(tankId)), "every one of the 200 read-modify-writes counted");

        List<BigDecimal[]> rows = jdbc.query("SELECT quantity_litres, balance_after_litres FROM fuel_stock_transactions"
                + " WHERE tank_id = ? ORDER BY id", (rs, row) -> new BigDecimal[] {rs.getBigDecimal(1), rs.getBigDecimal(2)}, tankId);
        assertEquals(1 + threads * perThread, rows.size());
        BigDecimal running = BigDecimal.ZERO;
        for (int i = 0; i < rows.size(); i++) {
            running = running.add(rows.get(i)[0]);
            assertEquals(0, running.compareTo(rows.get(i)[1]), "row " + i + " continues the previous balance");
        }
        assertEquals(threads * perThread,
                jdbc.queryForLong("SELECT count(*) FROM audit_logs WHERE action = 'STOCK_ADJUSTED' AND entity_id = ?", tankId));
    }

    @Test
    @DisplayName("concurrent losses can't overdraw: exactly the affordable ones succeed, the rest are INSUFFICIENT_STOCK")
    void concurrentLossesNeverGoNegative() throws Exception {
        long small = createTank("T2", "1000", "100", "100");
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        service.adjust(manager, small, adjust("LOSS", "30"), NONE);
                        return true;
                    } catch (com.petrolpump.exception.BusinessRuleException e) {
                        assertEquals("INSUFFICIENT_STOCK", e.errorCode());
                        return false;
                    }
                }));
            }
            start.countDown();
            int succeeded = 0;
            for (Future<Boolean> future : futures) {
                succeeded += future.get(60, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertEquals(3, succeeded, "100 L affords three 30 L losses");
        } finally {
            pool.shutdownNow();
        }
        assertEquals(0, new BigDecimal("10").compareTo(stock(small)));
    }

    @Test
    @DisplayName("if the ledger write fails, the stock change rolls back with it")
    void atomicWithTheLedger() {
        StockLedgerRepository failing = new StockLedgerRepository() {
            @Override
            public long append(long tank, StockMovementType type, BigDecimal quantity, BigDecimal balance, String reason,
                               String referenceType, Long referenceId, Long createdBy, Instant at) {
                throw new IllegalStateException("ledger unavailable");
            }

            @Override
            public Page<StockMovement> search(long tank, Instant from, Instant to, StockMovementType type, PageRequest request) {
                return ledger.search(tank, from, to, type, request);
            }

            @Override
            public Optional<StockMovement> findById(long tank, long movementId) {
                return ledger.findById(tank, movementId);
            }
        };
        DefaultStockMovementService broken = new DefaultStockMovementService(tanks, failing, categories, transactions,
                new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock), clock);

        assertThrows(IllegalStateException.class, () -> broken.adjust(manager, tankId, adjust("LOSS", "100"), NONE));

        assertEquals(0, new BigDecimal("5000").compareTo(stock(tankId)), "the tank update was rolled back");
        assertEquals(0, jdbc.queryForLong("SELECT count(*) FROM audit_logs WHERE action = 'STOCK_ADJUSTED'"));
    }

    @Test
    @DisplayName("V8 constraints: a type's sign and an adjustment's reason are enforced even when the application is bypassed")
    void ledgerConstraints() {
        Instant now = Instant.now();
        DataIntegrityViolationException sign = assertThrows(DataIntegrityViolationException.class, () -> ledger.append(tankId,
                StockMovementType.ADJUSTMENT_LOSS, new BigDecimal("5"), new BigDecimal("5005"), "Wrong sign", null, now));
        DataIntegrityViolationException reason = assertThrows(DataIntegrityViolationException.class, () -> ledger.append(tankId,
                StockMovementType.ADJUSTMENT_GAIN, new BigDecimal("5"), new BigDecimal("5005"), "  a ", null, now));

        assertEquals(DataIntegrityViolationException.Kind.CHECK, sign.kind());
        assertEquals("fuel_stock_transactions_sign_check", sign.constraint());
        assertEquals("fuel_stock_transactions_adjustment_reason_check", reason.constraint());
        ledger.append(tankId, StockMovementType.ADJUSTMENT_GAIN, new BigDecimal("5"), new BigDecimal("5005"), "Meter drift", null, now);
    }

    @Test
    @DisplayName("the SQL date filter matches calendar days in the business zone; newest first, then by id")
    void dateRange() {
        long lastOf29 = ledger.append(tankId, StockMovementType.ADJUSTMENT_LOSS, new BigDecimal("-1"), new BigDecimal("4999"),
                "Evaporation", null, Instant.parse("2026-11-29T18:29:59.999Z"));
        long firstOf30 = ledger.append(tankId, StockMovementType.ADJUSTMENT_GAIN, new BigDecimal("2"), new BigDecimal("5001"),
                "Meter drift", null, Instant.parse("2026-11-29T18:30:00Z"));
        long sameInstant = ledger.append(tankId, StockMovementType.ADJUSTMENT_LOSS, new BigDecimal("-1"), new BigDecimal("5000"),
                "Evaporation", null, Instant.parse("2026-11-29T18:30:00Z"));
        ledger.append(tankId, StockMovementType.ADJUSTMENT_LOSS, new BigDecimal("-1"), new BigDecimal("4999"),
                "Evaporation", null, Instant.parse("2026-11-30T18:30:00Z"));
        LocalDate nov30 = LocalDate.of(2026, 11, 30);
        PageRequest newestFirst = new PageRequest(0, 20, StockLedgerRepository.SORT_FIELDS.defaultSort());

        Page<StockMovementResponse> day = service.movements(tankId, nov30, nov30, null, newestFirst);
        Page<StockMovementResponse> losses = service.movements(tankId, LocalDate.of(2026, 11, 29), nov30,
                StockMovementType.ADJUSTMENT_LOSS, newestFirst);

        assertEquals(List.of(sameInstant, firstOf30), day.content().stream().map(StockMovementResponse::id).toList());
        assertEquals(2, day.totalElements());
        assertEquals(List.of(sameInstant, lastOf29), losses.content().stream().map(StockMovementResponse::id).toList());
        Page<StockMovementResponse> oldest = service.movements(tankId, LocalDate.of(2026, 11, 29), nov30, null,
                new PageRequest(0, 1, Sort.by(Sort.Order.asc("createdAt"))));
        assertEquals(List.of(lastOf29), oldest.content().stream().map(StockMovementResponse::id).toList());
        assertEquals(3, oldest.totalElements());
        assertTrue(ledger.findById(createTank("T9", "100", "0", "0"), lastOf29).isEmpty(), "another tank's row is not found");
    }

    @Test
    @DisplayName("the low-stock query returns live, active tanks strictly below their threshold")
    void lowStockQuery() {
        long below = createTank("T2", "10000", "2000", "100");
        createTank("T3", "10000", "2000", "2000");                       // at the threshold
        tankService.changeStatus(manager, createTank("T4", "10000", "2000", "0"), TankStatus.MAINTENANCE, NONE);
        tankService.delete(manager, createTank("T5", "10000", "2000", "0"), NONE);

        List<LowStockTankResponse> low = service.lowStock(10);

        assertEquals(List.of(below), low.stream().map(LowStockTankResponse::id).toList());
        assertEquals(0, new BigDecimal("1900").compareTo(low.get(0).shortfallLitres()));
    }
}
