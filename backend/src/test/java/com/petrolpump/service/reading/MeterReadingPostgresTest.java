package com.petrolpump.service.reading;

import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.dto.reading.ShiftResponse;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.dispenser.JdbcDispenserRepository;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.nozzle.JdbcFuelNozzleRepository;
import com.petrolpump.repository.reading.JdbcMeterReadingRepository;
import com.petrolpump.repository.reading.JdbcShiftRepository;
import com.petrolpump.repository.reading.MeterReadingRepository;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.tank.DefaultFuelTankService;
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

/** Meter readings against PostgreSQL: seeded shifts, generated columns, V11 constraints, concurrent opens (opt-in). */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class MeterReadingPostgresTest {

    private static final RequestMetadata NONE = RequestMetadata.none();
    private static final PageRequest DEFAULT = new PageRequest(0, 20, MeterReadingRepository.SORT_FIELDS.defaultSort());

    private Database database;
    private JdbcTemplate jdbc;
    private DefaultMeterReadingService service;
    private DefaultNozzleService nozzleService;
    private JdbcFuelNozzleRepository nozzles;
    private AuthenticatedUser attendant;
    private LocalDate yesterday;
    private long nozzleId;
    private long tankId;

    @BeforeEach
    void setUp() {
        database = new PostgresDatabaseFactory().open(TestDatabases.postgresFromEnvironment());
        TransactionManager transactions = new TransactionManager(database.dataSource());
        jdbc = new JdbcTemplate(transactions);
        clean();
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        yesterday = LocalDate.now(clock).minusDays(1);
        JdbcAuditLogger audit = new JdbcAuditLogger(jdbc, JsonCodec.defaultCodec(), clock);
        JdbcFuelCategoryRepository categories = new JdbcFuelCategoryRepository(jdbc, clock);
        JdbcFuelTankRepository tanks = new JdbcFuelTankRepository(jdbc, clock);
        JdbcDispenserRepository dispensers = new JdbcDispenserRepository(jdbc, clock);
        nozzles = new JdbcFuelNozzleRepository(jdbc, clock);
        service = new DefaultMeterReadingService(new JdbcMeterReadingRepository(jdbc, clock), new JdbcShiftRepository(jdbc), nozzles,
                dispensers, tanks, transactions, audit, clock);
        nozzleService = new DefaultNozzleService(nozzles, dispensers, tanks, categories, transactions, audit);
        long userId = jdbc.insertAndReturnId("INSERT INTO users (username, email, password_hash, full_name) VALUES (?, ?, ?, ?)",
                "ravi", "ravi@example.in", "$2a$04$hash", "Ravi");
        attendant = new AuthenticatedUser(userId, "ravi", Set.of(RoleCode.EMPLOYEE));
        AuthenticatedUser admin = new AuthenticatedUser(userId, "ravi", Set.of(RoleCode.ADMIN));
        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        tankId = new DefaultFuelTankService(tanks, new JdbcStockLedgerRepository(jdbc), categories, transactions, audit, clock)
                .create(admin, new FuelTankRequests.Create("T1", petrol, new BigDecimal("20000"), new BigDecimal("2000"), null), NONE).id();
        long d1 = new DefaultDispenserService(dispensers, transactions, audit)
                .create(admin, new DispenserRequests.Create("D1", "Front", null, null, null), NONE).id();
        nozzleId = nozzleService.create(admin, d1, new NozzleRequests.Create(1, tankId, new BigDecimal("1000")), NONE).id();
    }

    private void clean() {
        jdbc.update("TRUNCATE nozzle_meter_readings, fuel_nozzles, dispensers, tank_calibrations, fuel_stock_transactions, fuel_tanks,"
                + " fuel_price_history, fuel_categories RESTART IDENTITY CASCADE");
        jdbc.update("TRUNCATE audit_logs, users RESTART IDENTITY CASCADE");
    }

    @AfterEach
    void tearDown() {
        if (database != null) {
            clean();
            database.close();
        }
    }

    private MeterReadingResponse open(long shiftId, LocalDate day, String opening) {
        return service.open(attendant, nozzleId, new MeterReadingRequests.Open(shiftId, day, new BigDecimal(opening)), NONE);
    }

    private MeterReadingResponse close(long readingId, String closing) {
        return service.close(attendant, readingId, new MeterReadingRequests.Close(new BigDecimal(closing)), NONE);
    }

    @Test
    @DisplayName("V11 seeds Morning, Evening and Night; only the night shift crosses midnight (a generated column)")
    void seededShifts() {
        List<ShiftResponse> shifts = service.shifts();

        assertEquals(List.of("Morning", "Evening", "Night"), shifts.stream().map(ShiftResponse::name).toList());
        assertEquals(List.of(false, false, true), shifts.stream().map(ShiftResponse::crossesMidnight).toList());
    }

    @Test
    @DisplayName("a shift through SQL: the generated gap and dispensed columns agree with Java, and the nozzle's meter follows")
    void roundTrip() {
        long id = open(1, yesterday, "1012.5").id();
        MeterReadingResponse closed = close(id, "1462.625");

        assertEquals(new BigDecimal("450.125"), closed.dispensedLitres());
        assertEquals(new BigDecimal("12.500"), closed.openingGapLitres());
        assertEquals(0, new BigDecimal("450.125").compareTo(jdbc.queryForObject(
                "SELECT dispensed_litres FROM nozzle_meter_readings WHERE id = ?", (rs, row) -> rs.getBigDecimal(1), id)));
        assertEquals(0, new BigDecimal("12.5").compareTo(jdbc.queryForObject(
                "SELECT opening_gap_litres FROM nozzle_meter_readings WHERE id = ?", (rs, row) -> rs.getBigDecimal(1), id)));
        assertEquals(new BigDecimal("1462.625"), nozzles.findById(nozzleId).orElseThrow().currentMeterReading());
        assertEquals(List.of(id), service.discrepancies(yesterday, yesterday, DEFAULT).content().stream()
                .map(MeterReadingResponse::id).toList());
    }

    @Test
    @DisplayName("the V11 checks hold when the application is bypassed")
    void constraints() {
        long id = open(1, yesterday, "1000").id();
        long userId = attendant.userId();

        DataIntegrityViolationException secondOpen = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO nozzle_meter_readings (nozzle_id, shift_id, reading_date, previous_reading, opening_reading, opened_by,"
                        + " opened_at) VALUES (?, 2, ?, 1000, 1000, ?, now())", nozzleId, yesterday, userId));
        DataIntegrityViolationException backwards = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE nozzle_meter_readings SET closing_reading = 999, closed_by = ?, closed_at = now() WHERE id = ?", userId, id));
        DataIntegrityViolationException halfClosed = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE nozzle_meter_readings SET closing_reading = 1100 WHERE id = ?", id));
        DataIntegrityViolationException belowPrevious = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "UPDATE nozzle_meter_readings SET opening_reading = 999 WHERE id = ?", id));

        assertEquals("nozzle_meter_readings_one_open", secondOpen.constraint());
        assertEquals("nozzle_meter_readings_closing_check", backwards.constraint());
        assertEquals("nozzle_meter_readings_closed_together", halfClosed.constraint());
        assertEquals("nozzle_meter_readings_opening_check", belowPrevious.constraint());
    }

    @Test
    @DisplayName("eight attendants open the same nozzle at once: exactly one reading opens, the rest are READING_ALREADY_OPEN")
    void concurrentOpens() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < 8; t++) {
                LocalDate day = yesterday.minusDays(t);   // different days, so only the one-open rule can stop them
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        open(1, day, "1000");
                        return true;
                    } catch (BusinessRuleException e) {
                        assertEquals("READING_ALREADY_OPEN", e.errorCode());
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
        assertEquals(1, jdbc.queryForLong("SELECT count(*) FROM nozzle_meter_readings"));
    }

    @Test
    @DisplayName("an open reading pins the nozzle (SQL check); a correction moves the meter back in SQL too")
    void pinAndCorrect() {
        long id = open(1, yesterday, "1000").id();
        assertTrue(nozzles.hasOpenReading(nozzleId));
        assertEquals("READING_OPEN", assertThrows(BusinessRuleException.class, () -> nozzleService.delete(attendant, nozzleId, NONE))
                .errorCode());

        close(id, "1540");
        service.correct(attendant, id, new MeterReadingRequests.Correct(null, new BigDecimal("1450"), "Digits swapped"), NONE);

        assertEquals(new BigDecimal("1450.000"), nozzles.findById(nozzleId).orElseThrow().currentMeterReading());
        assertEquals(1, jdbc.queryForLong("SELECT count(*) FROM audit_logs WHERE action = 'METER_READING_CORRECTED'"));
    }
}
