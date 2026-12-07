package com.petrolpump.service.nozzle;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.nozzle.NozzleResponse;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.dispenser.JdbcDispenserRepository;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.nozzle.JdbcFuelNozzleRepository;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.tank.DefaultFuelTankService;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Nozzles against PostgreSQL: SQL, V10 constraints, in-use queries and the races the locks close (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class NozzlePostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcFuelNozzleRepository nozzles;
    private DefaultNozzleService service;
    private DefaultDispenserService dispenserService;
    private DefaultFuelTankService tankService;
    private AuthenticatedUser admin;
    private long petrolId;
    private long d1;
    private long t1;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        JdbcAuditLogger audit = new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock);
        JdbcFuelCategoryRepository categories = new JdbcFuelCategoryRepository(jdbc, clock);
        JdbcFuelTankRepository tanks = new JdbcFuelTankRepository(jdbc, clock);
        JdbcDispenserRepository dispensers = new JdbcDispenserRepository(jdbc, clock);
        nozzles = new JdbcFuelNozzleRepository(jdbc, clock);
        tankService = new DefaultFuelTankService(tanks, new JdbcStockLedgerRepository(jdbc), categories, transactions, audit, clock);
        dispenserService = new DefaultDispenserService(dispensers, transactions, audit);
        service = new DefaultNozzleService(nozzles, dispensers, tanks, categories, transactions, audit);
        long adminId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "admin", "admin@example.in", "$2a$04$hash", "Admin");
        admin = new AuthenticatedUser(adminId, "admin", Set.of(RoleCode.ADMIN));
        petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        d1 = dispenser("D1");
        t1 = tank("T1");
    }

    private long dispenser(String code) {
        return dispenserService.create(admin, new DispenserRequests.Create(code, "Island " + code, null, null, null), NONE).id();
    }

    private long tank(String number) {
        return tankService.create(admin, new FuelTankRequests.Create(number, petrolId, new BigDecimal("20000"),
                new BigDecimal("2000"), null), NONE).id();
    }

    private NozzleResponse fit(long dispenserId, int number, long tankId) {
        return service.create(admin, dispenserId, new NozzleRequests.Create(number, tankId, new BigDecimal("1000")), NONE);
    }

    private void clean() {
        jdbc.update("TRUNCATE fuel_nozzles, dispensers, tank_calibrations, fuel_stock_transactions, fuel_tanks, fuel_price_history,"
                + " fuel_categories RESTART IDENTITY CASCADE");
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
    @DisplayName("round trip through SQL; an update never rewrites the meter readings (11C owns the current one)")
    void roundTrip() {
        long id = fit(d1, 2, t1).id();
        jdbc.update("UPDATE fuel_nozzles SET current_meter_reading = 1250.125 WHERE id = ?", id);

        NozzleResponse renumbered = service.update(admin, id, new NozzleRequests.Update(3, t1), NONE);

        assertEquals("D1-N3", renumbered.label());
        assertEquals("PETROL", renumbered.fuelCategoryCode());
        assertEquals(new BigDecimal("1000.000"), renumbered.openingMeterReading());
        assertEquals(new BigDecimal("1250.125"), service.get(id).currentMeterReading());
    }

    @Test
    @DisplayName("numbers are unique per dispenser among live nozzles; removal frees the number")
    void numbers() {
        long n1 = fit(d1, 1, t1).id();
        fit(dispenser("D2"), 1, t1);

        assertThrows(DuplicateResourceException.class, () -> fit(d1, 1, t1));
        service.delete(admin, n1, NONE);
        fit(d1, 1, t1);
        assertEquals(1, jdbc.queryForLong("SELECT count(*) FROM fuel_nozzles WHERE deleted_at IS NOT NULL"));
    }

    @Test
    @DisplayName("the V10 constraints hold when the application is bypassed")
    void constraints() {
        DataIntegrityViolationException range = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO fuel_nozzles (dispenser_id, nozzle_number, tank_id) VALUES (?, 100, ?)", d1, t1));
        DataIntegrityViolationException backwards = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO fuel_nozzles (dispenser_id, nozzle_number, tank_id, opening_meter_reading, current_meter_reading)"
                        + " VALUES (?, 1, ?, 500, 499.999)", d1, t1));
        DataIntegrityViolationException noTank = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO fuel_nozzles (dispenser_id, nozzle_number, tank_id) VALUES (?, 1, 999)", d1));

        assertEquals("fuel_nozzles_number_range", range.constraint());
        assertEquals("fuel_nozzles_meter_not_below_opening", backwards.constraint());
        assertEquals(DataIntegrityViolationException.Kind.FOREIGN_KEY, noTank.kind());
    }

    @Test
    @DisplayName("the in-use queries: a tank or dispenser with a live nozzle can't be deleted; once removed, both can")
    void inUse() {
        long n1 = fit(d1, 1, t1).id();

        assertEquals("RESOURCE_IN_USE", assertThrows(BusinessRuleException.class, () -> tankService.delete(admin, t1, NONE)).errorCode());
        assertEquals("RESOURCE_IN_USE", assertThrows(BusinessRuleException.class,
                () -> dispenserService.delete(admin, d1, NONE)).errorCode());

        service.delete(admin, n1, NONE);
        dispenserService.delete(admin, d1, NONE);
        tankService.delete(admin, t1, NONE);
    }

    @Test
    @DisplayName("fitting a nozzle races deleting its tank 20 times: never both succeed, and no live nozzle points at a deleted tank")
    void fitVersusDeleteTank() throws Exception {
        for (int round = 0; round < 20; round++) {
            long tankId = tank("R" + round);
            int number = round + 1;
            List<Object> outcomes = race(
                    () -> fit(d1, number, tankId),
                    () -> {
                        tankService.delete(admin, tankId, NONE);
                        return "deleted";
                    });
            boolean fitted = outcomes.get(0) instanceof NozzleResponse;
            boolean deleted = "deleted".equals(outcomes.get(1));
            assertTrue(fitted != deleted, "round " + round + ": exactly one wins, got " + outcomes);
            if (deleted) {
                assertTrue(outcomes.get(0) instanceof ValidationException, "the fit saw no tank: " + outcomes.get(0));
            } else {
                assertTrue(outcomes.get(1) instanceof BusinessRuleException, "the delete saw the nozzle: " + outcomes.get(1));
            }
        }
        assertEquals(0, jdbc.queryForLong("SELECT count(*) FROM fuel_nozzles n JOIN fuel_tanks t ON t.id = n.tank_id"
                + " WHERE n.deleted_at IS NULL AND t.deleted_at IS NOT NULL"));
    }

    @Test
    @DisplayName("8 threads re-plumbing nozzles between two tanks on two dispensers finish without a deadlock")
    void noDeadlocks() throws Exception {
        long t2 = tank("T2");
        long d2 = dispenser("D2");
        List<Long> ids = new ArrayList<>();
        for (long dispenserId : new long[] {d1, d2}) {
            for (int number = 1; number <= 2; number++) {
                long id = fit(dispenserId, number, t1).id();
                service.changeStatus(admin, id, NozzleStatus.MAINTENANCE, NONE);
                ids.add(id);
            }
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < 8; t++) {
                int thread = t;
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < 15; i++) {
                        long id = ids.get((thread + i) % ids.size());
                        long target = (thread + i) % 2 == 0 ? t1 : t2;
                        NozzleResponse current = service.get(id);
                        service.update(admin, id, new NozzleRequests.Update(current.nozzleNumber(), target), NONE);
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);   // a deadlock abort would surface here as an ExecutionException
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(4, nozzles.count());
    }

    @Test
    @DisplayName("deleted dispensers and tanks are 404 / 422 for fitting")
    void deletedParents() {
        long d2 = dispenser("D2");
        long t2 = tank("T2");
        dispenserService.delete(admin, d2, NONE);
        tankService.delete(admin, t2, NONE);

        assertThrows(ResourceNotFoundException.class, () -> fit(d2, 1, t1));
        assertThrows(ValidationException.class, () -> fit(d1, 1, t2));
        assertFalse(nozzles.existsByNumber(d1, 1, null));
    }

    /** Runs both tasks at once; each slot holds the result or the exception thrown. */
    private static List<Object> race(Callable<Object> first, Callable<Object> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : List.of(first, second)) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (RuntimeException e) {
                        return e;
                    }
                }));
            }
            start.countDown();
            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }
}
