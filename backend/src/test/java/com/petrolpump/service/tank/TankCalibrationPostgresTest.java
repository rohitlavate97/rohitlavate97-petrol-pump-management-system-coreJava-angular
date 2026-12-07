package com.petrolpump.service.tank;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.tank.CalibrationRequests;
import com.petrolpump.entity.CalibrationPoint;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcTankCalibrationRepository;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Calibration charts against PostgreSQL (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class TankCalibrationPostgresTest {

    private Database database;
    private JdbcTemplate jdbc;
    private JdbcTankCalibrationRepository calibrations;
    private DefaultTankCalibrationService service;
    private AuthenticatedUser manager;
    private long tankId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        Clock clock = Clock.systemUTC();
        long fuelId = new JdbcFuelCategoryRepository(jdbc, clock).save(new FuelCategory("PETROL", "Petrol", null, BigDecimal.TEN)).id();
        JdbcFuelTankRepository tanks = new JdbcFuelTankRepository(jdbc, clock);
        tankId = tanks.save(new FuelTank("T1", fuelId, new BigDecimal("20000"), BigDecimal.ZERO)).id();
        calibrations = new JdbcTankCalibrationRepository(jdbc);
        service = new DefaultTankCalibrationService(tanks, calibrations, transactions,
                new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock));
        long userId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "manager", "manager@example.in", "$2a$04$hash", "Manager");
        manager = new AuthenticatedUser(userId, "manager", Set.of(RoleCode.MANAGER));
    }

    private void clean() {
        jdbc.update("TRUNCATE tank_calibrations, fuel_stock_transactions, fuel_tanks, fuel_price_history, fuel_categories RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE users RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    /** Chart number k: points (0, 0) and (100 * i, 100 * i + k) for i = 1..50 - distinguishable per k. */
    private static CalibrationRequests.Replace chart(int k) {
        List<CalibrationRequests.Point> points = new ArrayList<>();
        points.add(new CalibrationRequests.Point(BigDecimal.ZERO, BigDecimal.ZERO));
        for (int i = 1; i <= 50; i++) {
            points.add(new CalibrationRequests.Point(BigDecimal.valueOf(100L * i), BigDecimal.valueOf(100L * i + k)));
        }
        return new CalibrationRequests.Replace(points);
    }

    @Test
    @DisplayName("a chart round-trips ordered by dip with exact decimals; conversion interpolates")
    void roundTrip() {
        service.replace(manager, tankId, new CalibrationRequests.Replace(List.of(
                new CalibrationRequests.Point(new BigDecimal("1000"), new BigDecimal("9000")),
                new CalibrationRequests.Point(new BigDecimal("0"), new BigDecimal("0")),
                new CalibrationRequests.Point(new BigDecimal("2000.5"), new BigDecimal("20000")))), RequestMetadata.none());

        List<CalibrationPoint> stored = calibrations.findByTank(tankId);

        assertEquals(new BigDecimal("2000.5"), stored.get(2).dipMm());
        assertEquals(new BigDecimal("4500.000"), service.volumeAt(tankId, new BigDecimal("500")).volumeLitres());
    }

    @Test
    @DisplayName("eight concurrent replaces all succeed and leave exactly one complete chart (tank row lock)")
    void concurrentReplaces() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int k = 1; k <= threads; k++) {
                CalibrationRequests.Replace request = chart(k);
                futures.add(pool.submit(() -> {
                    start.await();
                    return service.replace(manager, tankId, request, RequestMetadata.none());
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        List<CalibrationPoint> stored = calibrations.findByTank(tankId);
        assertEquals(51, stored.size(), "one complete chart, not two merged ones");
        long k = stored.get(1).volumeLitres().longValue() - 100;
        assertTrue(k >= 1 && k <= threads);
        for (int i = 1; i <= 50; i++) {
            assertEquals(0, BigDecimal.valueOf(100L * i + k).compareTo(stored.get(i).volumeLitres()), "every row from chart " + k);
        }
    }
}
