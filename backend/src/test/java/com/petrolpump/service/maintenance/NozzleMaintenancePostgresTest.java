package com.petrolpump.service.maintenance;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceResponse;
import com.petrolpump.dto.maintenance.NozzleMaintenanceSummaryResponse;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.dispenser.JdbcDispenserRepository;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.maintenance.JdbcNozzleMaintenanceRepository;
import com.petrolpump.repository.maintenance.NozzleMaintenanceRepository;
import com.petrolpump.repository.nozzle.JdbcFuelNozzleRepository;
import com.petrolpump.repository.reading.JdbcMeterReadingRepository;
import com.petrolpump.repository.reading.JdbcShiftRepository;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.reading.DefaultMeterReadingService;
import com.petrolpump.service.tank.DefaultFuelTankService;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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

/** Nozzle maintenance against PostgreSQL: SQL summaries, V12 constraints, nozzle pin and concurrent starts (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class NozzleMaintenancePostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();
    private static final PageRequest DEFAULT = new PageRequest(0, 20, NozzleMaintenanceRepository.SORT_FIELDS.defaultSort());

    private Database database;
    private JdbcTemplate jdbc;
    private DefaultNozzleMaintenanceService service;
    private DefaultNozzleService nozzleService;
    private DefaultMeterReadingService readingService;
    private JdbcFuelNozzleRepository nozzles;
    private AuthenticatedUser manager;
    private Clock clock;
    private long dispenserId;
    private long nozzleId;
    private long secondNozzleId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        JdbcAuditLogger audit = new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock);
        JdbcFuelCategoryRepository categories = new JdbcFuelCategoryRepository(jdbc, clock);
        JdbcFuelTankRepository tanks = new JdbcFuelTankRepository(jdbc, clock);
        JdbcDispenserRepository dispensers = new JdbcDispenserRepository(jdbc, clock);
        nozzles = new JdbcFuelNozzleRepository(jdbc, clock);
        nozzleService = new DefaultNozzleService(nozzles, dispensers, tanks, categories, transactions, audit);
        readingService = new DefaultMeterReadingService(new JdbcMeterReadingRepository(jdbc, clock),
                new JdbcShiftRepository(jdbc), nozzles, dispensers, tanks, transactions, audit, clock);
        service = new DefaultNozzleMaintenanceService(new JdbcNozzleMaintenanceRepository(jdbc, clock), nozzles, dispensers,
                transactions, audit, clock);

        long userId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "asha", "asha@example.in", "$2a$04$hash", "Asha");
        manager = new AuthenticatedUser(userId, "asha", Set.of(RoleCode.ADMIN));
        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        long tankId = new DefaultFuelTankService(tanks, new JdbcStockLedgerRepository(jdbc), categories, transactions, audit, clock)
                .create(manager, new FuelTankRequests.Create("T1", petrol, new BigDecimal("20000"), new BigDecimal("2000"), null),
                        NONE).id();
        dispenserId = new DefaultDispenserService(dispensers, transactions, audit)
                .create(manager, new DispenserRequests.Create("D1", "Front", null, null, null), NONE).id();
        nozzleId = nozzleService.create(manager, dispenserId, new NozzleRequests.Create(1, tankId, new BigDecimal("1000")), NONE).id();
        secondNozzleId = nozzleService.create(manager, dispenserId, new NozzleRequests.Create(2, tankId, new BigDecimal("2000")), NONE).id();
    }

    private void clean() {
        jdbc.update("TRUNCATE nozzle_maintenance_logs, nozzle_meter_readings, fuel_nozzles, dispensers, tank_calibrations,"
                + " fuel_stock_transactions, fuel_tanks, fuel_price_history, fuel_categories RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE audit_logs, users RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    @Test
    @DisplayName("round trip through SQL: duration and cost aggregations match Java Duration and BigDecimal")
    void roundTripAndSummaries() {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        NozzleMaintenanceResponse m1 = service.start(manager, nozzleId,
                new NozzleMaintenanceRequests.Start("REPAIR", "Valve repair", now.minus(Duration.ofMinutes(90)), "Ramesh"), NONE);
        service.complete(manager, m1.id(),
                new NozzleMaintenanceRequests.Complete(new BigDecimal("450.25"), now.minus(Duration.ofMinutes(30)), null, null, true),
                NONE);

        NozzleMaintenanceResponse m2 = service.start(manager, nozzleId,
                new NozzleMaintenanceRequests.Start("CALIBRATION", "W&M calibration", now.minus(Duration.ofMinutes(25)), "W&M"), NONE);
        service.complete(manager, m2.id(),
                new NozzleMaintenanceRequests.Complete(new BigDecimal("1000.50"), now.minus(Duration.ofMinutes(5)), null, null, true),
                NONE);

        NozzleMaintenanceResponse cancelled = service.start(manager, nozzleId,
                new NozzleMaintenanceRequests.Start("INSPECTION", "Aborted check", now.minus(Duration.ofMinutes(4)), null), NONE);
        service.cancel(manager, cancelled.id(), new NozzleMaintenanceRequests.Cancel("False alarm", true), NONE);

        service.start(manager, secondNozzleId,
                new NozzleMaintenanceRequests.Start("CLEANING", "Ongoing cleaning", now.minus(Duration.ofMinutes(2)), null), NONE);

        NozzleMaintenanceSummaryResponse sum1 = service.summarizeNozzle(nozzleId, null, null);
        assertEquals(2, sum1.completedCount());
        assertEquals(0, sum1.inProgressCount());
        assertEquals(1, sum1.cancelledCount());
        assertEquals(Duration.ofMinutes(80), sum1.totalDuration());
        assertEquals(80L, sum1.totalDurationMinutes());
        assertEquals(new BigDecimal("1450.75"), sum1.totalCost());

        List<NozzleMaintenanceSummaryResponse> across = service.summarizeAcrossNozzles(dispenserId, null, null);
        assertEquals(List.of(nozzleId, secondNozzleId), across.stream().map(NozzleMaintenanceSummaryResponse::nozzleId).toList());
        assertEquals(1, service.forNozzle(secondNozzleId, null, null, null, null, DEFAULT).content().size());
    }

    @Test
    @DisplayName("the V12 check constraints and partial unique index hold when the application is bypassed")
    void constraints() {
        long id = service.start(manager, nozzleId,
                new NozzleMaintenanceRequests.Start("REPAIR", "Broken hose", null, null), NONE).id();
        long userId = manager.userId();

        DataIntegrityViolationException secondOpen = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO nozzle_maintenance_logs (nozzle_id, maintenance_type, description, status, started_at, started_by)"
                        + " VALUES (?, 'INSPECTION', 'Duplicate open', 'IN_PROGRESS', now(), ?)", nozzleId, userId));
        DataIntegrityViolationException negativeCost = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE nozzle_maintenance_logs SET status = 'COMPLETED', completed_at = started_at + interval '5 minutes',"
                        + " completed_by = ?, cost = -1.00 WHERE id = ?", userId, id));
        DataIntegrityViolationException badState = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE nozzle_maintenance_logs SET status = 'COMPLETED', completed_at = started_at WHERE id = ?", id));
        DataIntegrityViolationException badTimeOrder = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE nozzle_maintenance_logs SET status = 'COMPLETED', completed_at = started_at - interval '1 second',"
                        + " completed_by = ?, cost = 0 WHERE id = ?", userId, id));

        assertEquals("nozzle_maintenance_logs_one_open", secondOpen.constraint());
        assertEquals("nozzle_maintenance_logs_cost_check", negativeCost.constraint());
        assertEquals("nozzle_maintenance_logs_state_check", badState.constraint());
        assertEquals("nozzle_maintenance_logs_time_order_check", badTimeOrder.constraint());
    }

    @Test
    @DisplayName("eight concurrent start requests yield one open log; the rest fail with MAINTENANCE_ALREADY_OPEN")
    void concurrentStarts() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < 8; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        service.start(manager, nozzleId,
                                new NozzleMaintenanceRequests.Start("REPAIR", "Concurrent check", null, null), NONE);
                        return true;
                    } catch (BusinessRuleException e) {
                        assertEquals("MAINTENANCE_ALREADY_OPEN", e.errorCode());
                        return false;
                    }
                }));
            }
            start.countDown();
            int opened = 0;
            for (Future<Boolean> future : futures) {
                opened += future.get(30, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertEquals(1, opened);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, jdbc.queryForLong("SELECT count(*) FROM nozzle_maintenance_logs WHERE status = 'IN_PROGRESS'"));
    }

    @Test
    @DisplayName("open maintenance pins the nozzle in SQL; an open reading blocks starting maintenance")
    void nozzleGuardsAndReadingInteraction() {
        NozzleMaintenanceResponse openMaint = service.start(manager, nozzleId,
                new NozzleMaintenanceRequests.Start("REPAIR", "Seal replacement", null, null), NONE);
        assertTrue(nozzles.hasOpenMaintenance(nozzleId));
        assertEquals("MAINTENANCE_OPEN", assertThrows(BusinessRuleException.class,
                () -> nozzleService.changeStatus(manager, nozzleId, NozzleStatus.ACTIVE, NONE)).errorCode());
        assertEquals("MAINTENANCE_OPEN", assertThrows(BusinessRuleException.class,
                () -> nozzleService.delete(manager, nozzleId, NONE)).errorCode());

        service.complete(manager, openMaint.id(),
                new NozzleMaintenanceRequests.Complete(new BigDecimal("100.00"), null, null, null, true), NONE);
        assertEquals(NozzleStatus.ACTIVE, nozzles.findById(nozzleId).orElseThrow().status());

        LocalDate yesterday = LocalDate.now(clock).minusDays(1);
        readingService.open(manager, nozzleId, new MeterReadingRequests.Open(1L, yesterday, new BigDecimal("1000")), NONE);
        assertEquals("READING_OPEN", assertThrows(BusinessRuleException.class, () -> service.start(manager, nozzleId,
                new NozzleMaintenanceRequests.Start("CLEANING", "Blocked by reading", null, null), NONE)).errorCode());
    }
}
