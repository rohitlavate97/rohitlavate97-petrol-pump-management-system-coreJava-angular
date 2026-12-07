package com.petrolpump.service.purchasing;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.purchasing.JdbcPurchaseOrderRepository;
import com.petrolpump.repository.purchasing.JdbcSupplierRepository;
import com.petrolpump.repository.purchasing.PurchaseOrderRepository;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Suppliers and purchase orders against PostgreSQL: one-to-many batch SQL, V13 constraints and races (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class PurchasingPostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();
    private static final PageRequest DEFAULT = new PageRequest(0, 20, PurchaseOrderRepository.SORT_FIELDS.defaultSort());

    private Database database;
    private JdbcTemplate jdbc;
    private DefaultSupplierService supplierService;
    private DefaultPurchaseOrderService orderService;
    private AuthenticatedUser manager;
    private LocalDate today;
    private long petrolId;
    private long dieselId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        today = LocalDate.now(clock);
        JdbcAuditLogger audit = new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock);
        JdbcFuelCategoryRepository categories = new JdbcFuelCategoryRepository(jdbc, clock);
        JdbcSupplierRepository suppliers = new JdbcSupplierRepository(jdbc, clock);
        JdbcPurchaseOrderRepository orders = new JdbcPurchaseOrderRepository(jdbc, clock);
        supplierService = new DefaultSupplierService(suppliers, transactions, audit);
        orderService = new DefaultPurchaseOrderService(orders, suppliers, categories, transactions, audit, clock);

        long userId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "asha", "asha@example.in", "$2a$04$hash", "Asha");
        manager = new AuthenticatedUser(userId, "asha", Set.of(RoleCode.MANAGER));
        petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        dieselId = categories.save(new FuelCategory("DIESEL", "Diesel", null, new BigDecimal("92.35"))).id();
    }

    private void clean() {
        jdbc.update("TRUNCATE purchase_order_items, purchase_orders, suppliers, fuel_price_history, fuel_categories"
                + " RESTART IDENTITY CASCADE");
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
    @DisplayName("one-to-many round trip: sequence PO number, batch item insert, draft replacement, batch search")
    void roundTripOneToManyAndSearch() {
        long supplierId = supplierService.create(manager, new SupplierRequests.Create(
                "IOCL", "Indian Oil Corp", "27AAPFU0939F1ZV", "Amit", "9876543210", "amit@iocl.in", "Mumbai"), NONE).id();

        PurchaseOrderResponse created = orderService.create(manager, new PurchaseOrderRequests.Create(
                null, supplierId, today, today.plusDays(2), "Morning tanker", false,
                List.of(
                        new PurchaseOrderRequests.Item(petrolId, new BigDecimal("5000"), new BigDecimal("95.00"), new BigDecimal("18")),
                        new PurchaseOrderRequests.Item(dieselId, new BigDecimal("10000"), new BigDecimal("85.00"), BigDecimal.ZERO))),
                NONE);

        assertEquals("PO-" + today.getYear() + "-0001", created.poNumber());
        assertEquals(2, created.items().size());
        assertEquals(new BigDecimal("1410500.00"), created.totalAmount());

        PurchaseOrderResponse updated = orderService.update(manager, created.id(), new PurchaseOrderRequests.Update(
                supplierId, today, today.plusDays(3), "Revised",
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("6000"), new BigDecimal("95.00"), BigDecimal.ZERO))),
                NONE);
        assertEquals(1, updated.items().size());
        assertEquals(new BigDecimal("570000.00"), updated.totalAmount());

        orderService.changeStatus(manager, created.id(), new PurchaseOrderRequests.ChangeStatus("SUBMITTED", null), NONE);
        assertEquals("RESOURCE_IN_USE", assertThrows(BusinessRuleException.class,
                () -> supplierService.delete(manager, supplierId, NONE)).errorCode());

        orderService.changeStatus(manager, created.id(), new PurchaseOrderRequests.ChangeStatus("CANCELLED", "Deferred"), NONE);
        supplierService.delete(manager, supplierId, NONE);

        List<PurchaseOrderResponse> page = orderService.search(supplierId, PurchaseOrderStatus.CANCELLED, today, today, "0001",
                DEFAULT).content();
        assertEquals(1, page.size());
        assertEquals("IOCL", page.get(0).supplierCode());
        assertEquals(1, page.get(0).items().size());
    }

    @Test
    @DisplayName("the V13 constraints hold when the application is bypassed")
    void constraints() {
        long supplierId = supplierService.create(manager, new SupplierRequests.Create(
                "IOCL", "Indian Oil", "27AAPFU0939F1ZV", null, null, null, null), NONE).id();
        long poId = orderService.create(manager, new PurchaseOrderRequests.Create(
                "PO-100", supplierId, today, null, null, false,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("95"), null))), NONE).id();

        DataIntegrityViolationException dupSupplier = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO suppliers (code, name) VALUES ('IOCL', 'Other')"));
        DataIntegrityViolationException dupGstin = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO suppliers (code, name, gstin) VALUES ('BPCL', 'Bharat', '27AAPFU0939F1ZV')"));
        DataIntegrityViolationException badSum = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE purchase_orders SET total_amount = 1 WHERE id = ?", poId));
        DataIntegrityViolationException dupFuelLine = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO purchase_order_items (purchase_order_id, line_number, fuel_category_id, quantity_litres,"
                        + " unit_price, tax_rate, taxable_amount, tax_amount, line_total) VALUES (?, 2, ?, 100, 90, 0, 9000, 0, 9000)",
                poId, petrolId));

        assertEquals("suppliers_code_key", dupSupplier.constraint());
        assertEquals("suppliers_gstin_key", dupGstin.constraint());
        assertEquals("purchase_orders_amount_sum_check", badSum.constraint());
        assertEquals("purchase_order_items_fuel_key", dupFuelLine.constraint());
    }

    @Test
    @DisplayName("eight concurrent supplier creates with one code yield one winner and seven 409 duplicates")
    void concurrentSupplierCreates() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < 8; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        supplierService.create(manager, new SupplierRequests.Create(
                                "IOCL", "Indian Oil", null, null, null, null, null), NONE);
                        return true;
                    } catch (DuplicateResourceException e) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int created = 0;
            for (Future<Boolean> future : futures) {
                created += future.get(30, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertEquals(1, created);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("creating a PO and deleting its supplier serialize cleanly on the supplier lock")
    void createVsDeleteSupplierRace() throws Exception {
        long supplierId = supplierService.create(manager, new SupplierRequests.Create(
                "HPCL", "Hindustan Petroleum", null, null, null, null, null), NONE).id();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> createResult = pool.submit(() -> {
                start.await();
                try {
                    orderService.create(manager, new PurchaseOrderRequests.Create(null, supplierId, today, null, null, false,
                            List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("95"), null))),
                            NONE);
                    return "CREATED";
                } catch (ValidationException e) {
                    return "SUPPLIER_GONE";
                }
            });
            Future<String> deleteResult = pool.submit(() -> {
                start.await();
                try {
                    supplierService.delete(manager, supplierId, NONE);
                    return "DELETED";
                } catch (BusinessRuleException e) {
                    assertEquals("RESOURCE_IN_USE", e.errorCode());
                    return "IN_USE";
                }
            });
            start.countDown();
            String c = createResult.get(30, TimeUnit.SECONDS);
            String d = deleteResult.get(30, TimeUnit.SECONDS);
            assertTrue(("CREATED".equals(c) && "IN_USE".equals(d)) || ("SUPPLIER_GONE".equals(c) && "DELETED".equals(d)),
                    "Unexpected race result: create=" + c + ", delete=" + d);
        } finally {
            pool.shutdownNow();
        }
    }
}
