package com.petrolpump.service.sale;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.dto.sale.DailySalesSummaryResponse;
import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.dispenser.JdbcDispenserRepository;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.fuel.JdbcFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.nozzle.JdbcFuelNozzleRepository;
import com.petrolpump.repository.reading.JdbcMeterReadingRepository;
import com.petrolpump.repository.reading.JdbcShiftRepository;
import com.petrolpump.repository.reading.MeterReadingRepository;
import com.petrolpump.repository.sale.JdbcCustomerRepository;
import com.petrolpump.repository.sale.JdbcSaleRepository;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.repository.user.JdbcUserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.fuel.DefaultFuelCategoryService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.reading.DefaultMeterReadingService;
import com.petrolpump.service.sale.payment.PaymentStrategies;
import com.petrolpump.service.sale.receipt.SaleReceiptFormatter;
import com.petrolpump.service.tank.DefaultFuelTankService;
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
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sales, split payments, idempotency, cancellations, meter reconciliation and concurrency against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class SalePostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();
    private static final Instant FIXED_MORNING = Instant.parse("2026-12-08T04:30:00Z");
    private static final LocalDate BUSINESS_DAY = LocalDate.of(2026, 12, 8);
    private static final PageRequest MR_DEFAULT = new PageRequest(0, 20, MeterReadingRepository.SORT_FIELDS.defaultSort());

    private Database database;
    private TransactionManager transactions;
    private JdbcTemplate jdbc;
    private Clock clock;
    private JdbcAuditLogger audit;
    private JdbcUserRepository users;
    private JdbcFuelCategoryRepository categories;
    private JdbcFuelTankRepository tanks;
    private JdbcStockLedgerRepository ledger;
    private JdbcDispenserRepository dispensers;
    private JdbcFuelNozzleRepository nozzles;
    private JdbcShiftRepository shifts;
    private JdbcCustomerRepository customers;
    private JdbcSaleRepository sales;

    private DefaultFuelCategoryService fuelService;
    private DefaultFuelTankService tankService;
    private DefaultDispenserService dispenserService;
    private DefaultNozzleService nozzleService;
    private DefaultMeterReadingService meterReadingService;
    private DefaultSaleService service;

    private AuthenticatedUser attendant;
    private AuthenticatedUser manager;
    private AuthenticatedUser admin;
    private long petrolId;
    private long dieselId;
    private long tank1Id;
    private long tank2Id;
    private long nozzle1Id;
    private long nozzle2Id;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        clock = Clock.fixed(FIXED_MORNING, ZoneId.of("Asia/Kolkata"));
        audit = new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock);
        users = new JdbcUserRepository(jdbc, transactions, clock);
        categories = new JdbcFuelCategoryRepository(jdbc, clock);
        tanks = new JdbcFuelTankRepository(jdbc, clock);
        ledger = new JdbcStockLedgerRepository(jdbc);
        dispensers = new JdbcDispenserRepository(jdbc, clock);
        nozzles = new JdbcFuelNozzleRepository(jdbc, clock);
        shifts = new JdbcShiftRepository(jdbc);
        JdbcMeterReadingRepository readings = new JdbcMeterReadingRepository(jdbc, clock);
        customers = new JdbcCustomerRepository(jdbc, clock);
        sales = new JdbcSaleRepository(jdbc, clock);

        fuelService = new DefaultFuelCategoryService(
                categories, new JdbcFuelPriceHistoryRepository(jdbc), transactions, audit, clock);
        tankService = new DefaultFuelTankService(tanks, ledger, categories, transactions, audit, clock);
        dispenserService = new DefaultDispenserService(dispensers, transactions, audit);
        nozzleService = new DefaultNozzleService(nozzles, dispensers, tanks, categories, transactions, audit);
        meterReadingService = new DefaultMeterReadingService(
                readings, shifts, nozzles, dispensers, tanks, sales, transactions, audit, clock);

        PaymentStrategies strategies = PaymentStrategies.defaults();
        service = new DefaultSaleService(sales, customers, nozzles, dispensers, tanks, categories, shifts, ledger,
                users, strategies, new SaleReceiptFormatter(strategies), transactions, audit, clock, "Apex Fuel Station");

        long empId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "ravi", "ravi@example.in", "$2a$04$hash", "Ravi Kumar");
        long mgrId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "asha", "asha@example.in", "$2a$04$hash", "Asha Kulkarni");
        long admId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "admin", "admin@example.in", "$2a$04$hash", "Admin");

        attendant = new AuthenticatedUser(empId, "ravi", Set.of(RoleCode.EMPLOYEE));
        manager = new AuthenticatedUser(mgrId, "asha", Set.of(RoleCode.MANAGER));
        admin = new AuthenticatedUser(admId, "admin", Set.of(RoleCode.ADMIN));

        petrolId = fuelService.create(admin, new FuelCategoryRequests.Create(
                "PETROL", "Petrol", null, new BigDecimal("105.50")), NONE).id();
        dieselId = fuelService.create(admin, new FuelCategoryRequests.Create(
                "DIESEL", "Diesel", null, new BigDecimal("92.00")), NONE).id();

        tank1Id = tankService.create(admin, new FuelTankRequests.Create(
                "T1", petrolId, new BigDecimal("20000"), new BigDecimal("1000"), new BigDecimal("5000")), NONE).id();
        tank2Id = tankService.create(admin, new FuelTankRequests.Create(
                "T2", dieselId, new BigDecimal("20000"), new BigDecimal("1000"), new BigDecimal("5000")), NONE).id();

        long d1 = dispenserService.create(admin, new DispenserRequests.Create("D1", "Front", null, null, null), NONE).id();
        nozzle1Id = nozzleService.create(admin, d1, new NozzleRequests.Create(1, tank1Id, new BigDecimal("1000")), NONE).id();
        nozzle2Id = nozzleService.create(admin, d1, new NozzleRequests.Create(2, tank2Id, new BigDecimal("2000")), NONE).id();
    }

    private void clean() {
        jdbc.update("TRUNCATE payments, sale_items, sales, customers, nozzle_meter_readings, nozzle_maintenance_logs, "
                + "fuel_nozzles, dispensers, tank_calibrations, fuel_stock_transactions, fuel_tanks, "
                + "fuel_price_history, fuel_categories RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE audit_logs, users RESTART IDENTITY CASCADE");
        jdbc.update("ALTER SEQUENCE sale_number_seq RESTART WITH 1");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    @Test
    @DisplayName("round trip: split-payment sale, price snapshot, ledger SALE entry, daily summary, and shift discrepancy join")
    void roundTripPriceSnapshotSummaryAndDiscrepancy() {
        long readingId = meterReadingService.open(attendant, nozzle1Id,
                new MeterReadingRequests.Open(1L, BUSINESS_DAY, new BigDecimal("1000.000")), NONE).id();

        SaleResponse sale = service.record(attendant, "idem-pg-1", new SaleRequests.Create(
                null,
                new SaleRequests.CustomerInfo("Rohan", "9876543210", null, "MH12AB1234"),
                1L, BUSINESS_DAY,
                List.of(
                        new SaleRequests.Item(nozzle1Id, new BigDecimal("20.000")),
                        new SaleRequests.Item(nozzle2Id, new BigDecimal("10.000"))),
                List.of(
                        new SaleRequests.PaymentInput("CASH", new BigDecimal("2000.00"), null),
                        new SaleRequests.PaymentInput("CARD", new BigDecimal("1030.00"), "RRN-1001"))), NONE).sale();

        assertEquals("SALE-2026-000001", sale.saleNumber());
        assertEquals(new BigDecimal("3030.00"), sale.totalAmount());
        assertEquals(new BigDecimal("4980.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());
        assertEquals(new BigDecimal("4990.000"), tanks.findById(tank2Id).orElseThrow().currentStockLitres());

        // Price increase after sale must preserve historical snapshot
        fuelService.changePrice(admin, petrolId,
                new FuelCategoryRequests.ChangePrice(new BigDecimal("112.00"), "Revised"), NONE);
        assertEquals(new BigDecimal("105.50"), service.get(manager, sale.id()).items().get(0).unitPrice());
        assertTrue(categories.isInUse(petrolId));

        // Meter reading closes at 1025 L (dispensed 25 L vs 20 L billed = 5 L discrepancy)
        meterReadingService.close(attendant, readingId, new MeterReadingRequests.Close(new BigDecimal("1025.000")), NONE);
        List<MeterReadingResponse> discrepancies = meterReadingService.discrepancies(BUSINESS_DAY, BUSINESS_DAY, MR_DEFAULT)
                .content();
        assertEquals(1, discrepancies.size());
        assertEquals(new BigDecimal("20.000"), discrepancies.get(0).recordedSalesLitres());
        assertEquals(new BigDecimal("5.000"), discrepancies.get(0).salesVarianceLitres());

        DailySalesSummaryResponse summary = service.dailySummary(BUSINESS_DAY);
        assertEquals(1L, summary.completedCount());
        assertEquals(new BigDecimal("30.000"), summary.totalLitres());
        assertEquals(new BigDecimal("3030.00"), summary.totalAmount());
        assertEquals(2, summary.byFuel().size());
        assertEquals(2, summary.byPaymentMethod().size());
    }

    @Test
    @DisplayName("enforces idempotency, cancellation reversals, V15 SQL checks, and full transaction rollback on ledger failure")
    void idempotencyCancellationConstraintsAndRollback() {
        SaleRequests.Create req = new SaleRequests.Create(
                null, null, 1L, BUSINESS_DAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("50.000"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("5275.00"), null)));

        SaleService.RecordOutcome first = service.record(attendant, "idem-cancel-1", req, NONE);
        SaleService.RecordOutcome second = service.record(attendant, "idem-cancel-1", req, NONE);
        assertFalse(first.replayed());
        assertTrue(second.replayed());
        assertEquals(first.sale().id(), second.sale().id());
        assertEquals(new BigDecimal("4950.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());

        SaleResponse cancelled = service.cancel(manager, first.sale().id(),
                new SaleRequests.Cancel("Wrong quantity entered"), NONE);
        assertEquals("CANCELLED", cancelled.status());
        assertEquals(new BigDecimal("5000.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());
        assertEquals(1, jdbc.queryForLong(
                "SELECT count(*) FROM fuel_stock_transactions WHERE movement_type = 'SALE_REVERSAL' AND reference_id = ?",
                first.sale().id()));

        // V15 SQL constraints hold when bypassed directly
        DataIntegrityViolationException badSaleTotal = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE sales SET total_amount = 0 WHERE id = ?", first.sale().id()));
        DataIntegrityViolationException badCancelTogether = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE sales SET status = 'COMPLETED' WHERE id = ?", first.sale().id()));
        DataIntegrityViolationException badPaymentMethod = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO payments (sale_id, line_number, method, amount, paid_at) VALUES (?, 2, 'CRYPTO', 100, now())",
                first.sale().id()));
        DataIntegrityViolationException wrongSignSale = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO fuel_stock_transactions (tank_id, movement_type, quantity_litres, balance_after_litres, reason) "
                        + "VALUES (?, 'SALE', 10, 5010, 'positive sale forbidden')", tank1Id));

        assertEquals("sales_total_check", badSaleTotal.constraint());
        assertEquals("sales_cancel_together", badCancelTogether.constraint());
        assertEquals("payments_method_check", badPaymentMethod.constraint());
        assertEquals("fuel_stock_transactions_sign_check", wrongSignSale.constraint());

        // Atomic rollback if ledger append fails inside sale transaction
        StockLedgerRepository failingLedger = new StockLedgerRepository() {
            @Override
            public long append(long tankId, StockMovementType type, BigDecimal signedQty, BigDecimal balanceAfter,
                               String reason, String referenceType, Long referenceId, Long createdBy, Instant at) {
                throw new IllegalStateException("ledger write failed");
            }

            @Override
            public Page<StockMovement> search(long id, Instant from, Instant to, StockMovementType type, PageRequest p) {
                return ledger.search(id, from, to, type, p);
            }

            @Override
            public Optional<StockMovement> findById(long id, long movementId) {
                return ledger.findById(id, movementId);
            }
        };
        PaymentStrategies strategies = PaymentStrategies.defaults();
        DefaultSaleService brokenService = new DefaultSaleService(
                sales, customers, nozzles, dispensers, tanks, categories, shifts, failingLedger, users,
                strategies, new SaleReceiptFormatter(strategies), transactions, audit, clock, "Apex Fuel Station");

        assertThrows(IllegalStateException.class, () -> brokenService.record(attendant, null, req, NONE));
        assertEquals(new BigDecimal("5000.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());
        assertEquals(1, jdbc.queryForLong("SELECT count(*) FROM sales"));
    }

    @Test
    @DisplayName("12 concurrent sales racing for 5000 L via CompletableFuture yield 5 winners, 7 INSUFFICIENT_STOCK, zero negative stock, and no deadlocks")
    void concurrentSalesNeverCorruptStockOrDeadlock() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(12);
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<String>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < 12; t++) {
                futures.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        start.await();
                        service.record(attendant, null, new SaleRequests.Create(
                                null, null, 1L, BUSINESS_DAY,
                                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("1000.000"))),
                                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("105500.00"), null))), NONE);
                        return "OK";
                    } catch (BusinessRuleException e) {
                        return e.errorCode();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return "INTERRUPTED";
                    }
                }, pool));
            }
            start.countDown();
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);

            int ok = 0;
            int insufficient = 0;
            for (CompletableFuture<String> future : futures) {
                String result = future.get();
                if ("OK".equals(result)) {
                    ok++;
                } else if ("INSUFFICIENT_STOCK".equals(result)) {
                    insufficient++;
                }
            }
            assertEquals(5, ok);
            assertEquals(7, insufficient);
            assertEquals(new BigDecimal("0.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());
            assertEquals(5L, jdbc.queryForLong("SELECT count(*) FROM sales WHERE status = 'COMPLETED'"));

            // Reverse-order multi-tank sales ((N1, N2) vs (N2, N1)) must not deadlock
            List<CompletableFuture<String>> reverseOrderFutures = new ArrayList<>();
            CountDownLatch multiStart = new CountDownLatch(1);
            for (int t = 0; t < 8; t++) {
                boolean forward = t % 2 == 0;
                List<SaleRequests.Item> items = forward
                        ? List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("100")),
                                new SaleRequests.Item(nozzle2Id, new BigDecimal("100")))
                        : List.of(new SaleRequests.Item(nozzle2Id, new BigDecimal("100")),
                                new SaleRequests.Item(nozzle1Id, new BigDecimal("100")));
                reverseOrderFutures.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        multiStart.await();
                        service.record(attendant, null, new SaleRequests.Create(
                                null, null, 1L, BUSINESS_DAY, items,
                                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("19750.00"), null))), NONE);
                        return "OK";
                    } catch (BusinessRuleException e) {
                        return e.errorCode();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return "INTERRUPTED";
                    }
                }, pool));
            }
            multiStart.countDown();
            CompletableFuture.allOf(reverseOrderFutures.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);
            for (CompletableFuture<String> future : reverseOrderFutures) {
                assertEquals("INSUFFICIENT_STOCK", future.get());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("8 concurrent requests sharing one Idempotency-Key dispense stock once and return the same sale id")
    void concurrentIdempotencyRetries() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        SaleRequests.Create req = new SaleRequests.Create(
                null, null, 1L, BUSINESS_DAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("100.000"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("10550.00"), null)));
        List<CompletableFuture<Long>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < 8; t++) {
                futures.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        start.await();
                        return service.record(attendant, "shared-race-key", req, NONE).sale().id();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }, pool));
            }
            start.countDown();
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);
            Set<Long> ids = new HashSet<>();
            for (CompletableFuture<Long> future : futures) {
                ids.add(future.get());
            }
            assertEquals(1, ids.size());
            assertEquals(new BigDecimal("4900.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());
        } finally {
            pool.shutdownNow();
        }
    }
}
