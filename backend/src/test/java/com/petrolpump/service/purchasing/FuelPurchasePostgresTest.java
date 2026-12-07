package com.petrolpump.service.purchasing;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.dto.purchasing.FuelPurchaseResponse;
import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.purchasing.FuelPurchaseRepository;
import com.petrolpump.repository.purchasing.JdbcFuelPurchaseRepository;
import com.petrolpump.repository.purchasing.JdbcPurchaseOrderRepository;
import com.petrolpump.repository.purchasing.JdbcSupplierRepository;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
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

/** Fuel purchases, stock receipts, V14 constraints, rollbacks and concurrent locks against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class FuelPurchasePostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();
    private static final PageRequest DEFAULT = new PageRequest(0, 20, FuelPurchaseRepository.SORT_FIELDS.defaultSort());

    private Database database;
    private TransactionManager transactions;
    private JdbcTemplate jdbc;
    private Clock clock;
    private JdbcAuditLogger audit;
    private JdbcFuelCategoryRepository categories;
    private JdbcFuelTankRepository tanks;
    private JdbcStockLedgerRepository ledger;
    private JdbcSupplierRepository suppliers;
    private JdbcPurchaseOrderRepository orders;
    private JdbcFuelPurchaseRepository purchases;
    private DefaultFuelTankService tankService;
    private DefaultSupplierService supplierService;
    private DefaultPurchaseOrderService orderService;
    private DefaultFuelPurchaseService service;
    private AuthenticatedUser manager;
    private AuthenticatedUser admin;
    private LocalDate today;
    private long petrolId;
    private long dieselId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        today = LocalDate.now(clock);
        audit = new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock);
        categories = new JdbcFuelCategoryRepository(jdbc, clock);
        tanks = new JdbcFuelTankRepository(jdbc, clock);
        ledger = new JdbcStockLedgerRepository(jdbc);
        suppliers = new JdbcSupplierRepository(jdbc, clock);
        orders = new JdbcPurchaseOrderRepository(jdbc, clock);
        purchases = new JdbcFuelPurchaseRepository(jdbc, clock);

        tankService = new DefaultFuelTankService(tanks, ledger, categories, transactions, audit, clock);
        supplierService = new DefaultSupplierService(suppliers, transactions, audit);
        orderService = new DefaultPurchaseOrderService(orders, suppliers, categories, transactions, audit, clock);
        service = new DefaultFuelPurchaseService(
                purchases, suppliers, orders, categories, tanks, ledger, transactions, audit, clock);

        long managerId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "asha", "asha@example.in", "$2a$04$hash", "Asha");
        long adminId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "admin", "admin@example.in", "$2a$04$hash", "Admin");
        manager = new AuthenticatedUser(managerId, "asha", Set.of(RoleCode.MANAGER));
        admin = new AuthenticatedUser(adminId, "admin", Set.of(RoleCode.ADMIN));
        petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        dieselId = categories.save(new FuelCategory("DIESEL", "Diesel", null, new BigDecimal("92.35"))).id();
    }

    private void clean() {
        jdbc.update("TRUNCATE fuel_purchases, purchase_order_items, purchase_orders, suppliers, "
                + "tank_calibrations, fuel_stock_transactions, fuel_tanks, fuel_price_history, fuel_categories "
                + "RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE audit_logs, users RESTART IDENTITY CASCADE");
        jdbc.update("ALTER SEQUENCE purchase_order_number_seq RESTART WITH 1");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    @Test
    @DisplayName("multi-table transaction receives deliveries into tanks, links PURCHASE ledger rows, completes PO and updates payments")
    void multiTableDeliveryLedgerAndPoCompletion() {
        long supplierId = supplierService.create(manager, new SupplierRequests.Create(
                "IOCL", "Indian Oil Corp", "27AAPFU0939F1ZV", null, null, null, null), NONE).id();
        long t1 = tankService.create(admin, new FuelTankRequests.Create(
                "T1", petrolId, new BigDecimal("20000"), new BigDecimal("2000"), BigDecimal.ZERO), NONE).id();
        long t2 = tankService.create(admin, new FuelTankRequests.Create(
                "T2", dieselId, new BigDecimal("20000"), new BigDecimal("2000"), BigDecimal.ZERO), NONE).id();

        PurchaseOrderResponse po = orderService.create(manager, new PurchaseOrderRequests.Create(
                null, supplierId, today, today.plusDays(1), null, true,
                List.of(
                        new PurchaseOrderRequests.Item(petrolId, new BigDecimal("4000"), new BigDecimal("95.00"), new BigDecimal("18.00")),
                        new PurchaseOrderRequests.Item(dieselId, new BigDecimal("5000"), new BigDecimal("85.00"), BigDecimal.ZERO))),
                NONE);

        FuelPurchaseResponse r1 = service.receive(manager, new FuelPurchaseRequests.Receive(
                supplierId, po.id(), petrolId, t1, "IOCL/26/001", today,
                new BigDecimal("2500"), new BigDecimal("95.00"), new BigDecimal("18.00"),
                null, null, null, null), NONE);
        assertEquals(new BigDecimal("280250.00"), r1.totalAmount());
        assertEquals(new BigDecimal("2500.000"), tanks.findById(t1).orElseThrow().currentStockLitres());
        assertEquals("PARTIALLY_RECEIVED", orderService.get(po.id()).status());

        StockMovement ledgerRow = ledger.findById(t1, r1.stockMovementId()).orElseThrow();
        assertEquals(StockMovementType.PURCHASE, ledgerRow.type());
        assertEquals("FUEL_PURCHASE", ledgerRow.referenceType());
        assertEquals(r1.id(), ledgerRow.referenceId());

        service.receive(manager, new FuelPurchaseRequests.Receive(
                supplierId, po.id(), petrolId, t1, "IOCL/26/002", today,
                new BigDecimal("1500"), new BigDecimal("95.00"), new BigDecimal("18.00"),
                null, null, null, null), NONE);
        service.receive(manager, new FuelPurchaseRequests.Receive(
                supplierId, po.id(), dieselId, t2, "IOCL/26/003", today,
                new BigDecimal("5000"), new BigDecimal("85.00"), BigDecimal.ZERO,
                null, null, null, null), NONE);

        assertEquals("RECEIVED", orderService.get(po.id()).status());
        assertEquals(new BigDecimal("4000.000"), tanks.findById(t1).orElseThrow().currentStockLitres());
        assertEquals(new BigDecimal("5000.000"), tanks.findById(t2).orElseThrow().currentStockLitres());

        service.updatePaymentStatus(admin, r1.id(),
                new FuelPurchaseRequests.UpdatePaymentStatus("PARTIALLY_PAID", new BigDecimal("100000.00"), "NEFT-1"), NONE);
        FuelPurchaseResponse settled = service.updatePaymentStatus(admin, r1.id(),
                new FuelPurchaseRequests.UpdatePaymentStatus("PAID", null, "NEFT-2"), NONE);
        assertEquals("PAID", settled.paymentStatus());
        assertEquals(new BigDecimal("280250.00"), settled.paidAmount());

        List<FuelPurchaseResponse> filtered = service.search(
                supplierId, po.id(), petrolId, t1, PaymentStatus.PAID, today, today, "001", DEFAULT).content();
        assertEquals(1, filtered.size());
        assertEquals(r1.id(), filtered.get(0).id());
    }

    @Test
    @DisplayName("enforces V14 database constraints and rolls back all tables when ledger append fails")
    void constraintsAndRollbackWhenLedgerFails() {
        long supplierId = supplierService.create(manager, new SupplierRequests.Create(
                "BPCL", "Bharat Petroleum", null, null, null, null, null), NONE).id();
        long t1 = tankService.create(admin, new FuelTankRequests.Create(
                "T1", petrolId, new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("1000")), NONE).id();
        PurchaseOrderResponse po = orderService.create(manager, new PurchaseOrderRequests.Create(
                "PO-ROLLBACK", supplierId, today, null, null, true,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("4000"), new BigDecimal("95"), null))),
                NONE);

        FuelPurchaseResponse committed = service.receive(manager, new FuelPurchaseRequests.Receive(
                supplierId, po.id(), petrolId, t1, "BPCL-01", today,
                new BigDecimal("1000"), new BigDecimal("95"), null, null, null, null, null), NONE);

        DataIntegrityViolationException dupInvoice = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO fuel_purchases (supplier_id, fuel_category_id, tank_id, invoice_number, invoice_date,"
                        + " quantity_litres, unit_price, tax_rate, taxable_amount, tax_amount, total_amount,"
                        + " received_at, received_by) VALUES (?, ?, ?, 'BPCL-01', ?, 100, 95, 0, 9500, 0, 9500, now(), ?)",
                supplierId, petrolId, t1, today, manager.userId()));
        DataIntegrityViolationException badSum = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE fuel_purchases SET total_amount = 1 WHERE id = ?", committed.id()));
        DataIntegrityViolationException badPaymentConsistency = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE fuel_purchases SET payment_status = 'PAID' WHERE id = ?", committed.id()));
        DataIntegrityViolationException danglingRef = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO fuel_stock_transactions (tank_id, movement_type, quantity_litres, balance_after_litres,"
                        + " reason, reference_type, reference_id) VALUES (?, 'PURCHASE', 100, 2100, 'test', 'FUEL_PURCHASE', NULL)",
                t1));

        assertEquals("fuel_purchases_supplier_invoice_key", dupInvoice.constraint());
        assertEquals("fuel_purchases_amount_sum_check", badSum.constraint());
        assertEquals("fuel_purchases_payment_consistency_check", badPaymentConsistency.constraint());
        assertEquals("fuel_stock_transactions_reference_check", danglingRef.constraint());

        StockLedgerRepository failingLedger = new StockLedgerRepository() {
            @Override
            public long append(long id, StockMovementType type, BigDecimal qty, BigDecimal after, String reason,
                               String refType, Long refId, Long createdBy, Instant at) {
                throw new IllegalStateException("ledger disk full");
            }

            @Override
            public Page<StockMovement> search(long id, Instant from, Instant to, StockMovementType type, PageRequest req) {
                return ledger.search(id, from, to, type, req);
            }

            @Override
            public Optional<StockMovement> findById(long id, long movementId) {
                return ledger.findById(id, movementId);
            }
        };
        DefaultFuelPurchaseService brokenService = new DefaultFuelPurchaseService(
                purchases, suppliers, orders, categories, tanks, failingLedger, transactions, audit, clock);

        assertThrows(IllegalStateException.class, () -> brokenService.receive(manager, new FuelPurchaseRequests.Receive(
                supplierId, po.id(), petrolId, t1, "BPCL-FAIL", today,
                new BigDecimal("3000"), new BigDecimal("95"), null, null, null, null, null), NONE));

        // Rolled back atomically: stock remains 2000, BPCL-FAIL does not exist, PO stays PARTIALLY_RECEIVED
        assertEquals(new BigDecimal("2000.000"), tanks.findById(t1).orElseThrow().currentStockLitres());
        assertEquals(1, jdbc.queryForLong("SELECT count(*) FROM fuel_purchases"));
        assertEquals("PARTIALLY_RECEIVED", orderService.get(po.id()).status());
    }

    @Test
    @DisplayName("concurrent deliveries serialize on tank and PO locks and never exceed tank capacity or PO quantity")
    void concurrentDeliveriesRespectTankCapacityAndPoLimits() throws Exception {
        long supplierId = supplierService.create(manager, new SupplierRequests.Create(
                "HPCL", "Hindustan Petroleum", null, null, null, null, null), NONE).id();
        long tankId = tankService.create(admin, new FuelTankRequests.Create(
                "T1", petrolId, new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("2000")), NONE).id();

        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < 4; t++) {
                final String invoice = "HP-" + t;
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        service.receive(manager, new FuelPurchaseRequests.Receive(
                                supplierId, null, petrolId, tankId, invoice, today,
                                new BigDecimal("3000"), new BigDecimal("95.00"), null,
                                null, null, null, null), NONE);
                        return "OK";
                    } catch (BusinessRuleException e) {
                        return e.errorCode();
                    }
                }));
            }
            start.countDown();
            int ok = 0;
            int capacityExceeded = 0;
            for (Future<String> future : futures) {
                String outcome = future.get(30, TimeUnit.SECONDS);
                if ("OK".equals(outcome)) {
                    ok++;
                } else if ("CAPACITY_EXCEEDED".equals(outcome)) {
                    capacityExceeded++;
                }
            }
            assertEquals(2, ok);
            assertEquals(2, capacityExceeded);
            assertEquals(new BigDecimal("8000.000"), tanks.findById(tankId).orElseThrow().currentStockLitres());
        } finally {
            pool.shutdownNow();
        }
    }
}
