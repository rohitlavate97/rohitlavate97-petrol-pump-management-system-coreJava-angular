package com.petrolpump.service.reading;

import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.reading.InMemoryMeterReadingRepository;
import com.petrolpump.repository.reading.InMemoryShiftRepository;
import com.petrolpump.repository.reading.MeterReadingRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultMeterReadingServiceTest {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    /** 4 Dec 2026, 10:00 in India: the Morning shift (06:00-14:00) is running. */
    private static final Instant TEN_AM = Instant.parse("2026-12-04T04:30:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);
    private static final AuthenticatedUser ATTENDANT = new AuthenticatedUser(21, "ravi", Set.of(RoleCode.EMPLOYEE));
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(9, "asha.k", Set.of(RoleCode.MANAGER));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, MeterReadingRepository.SORT_FIELDS.defaultSort());

    /** A clock the test moves forward. */
    private static final class TestClock extends Clock {
        private Instant now;

        TestClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return INDIA;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private TestClock clock;
    private InMemoryFuelNozzleRepository nozzles;
    private InMemoryMeterReadingRepository readings;
    private RecordingAuditLogger audit;
    private DefaultMeterReadingService service;
    private long n1;

    @BeforeEach
    void setUp() {
        clock = new TestClock(TEN_AM);
        nozzles = new InMemoryFuelNozzleRepository(clock);
        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock);
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        readings = new InMemoryMeterReadingRepository(clock);
        audit = new RecordingAuditLogger();
        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        long d1 = dispensers.save(new Dispenser("D1", "Front", null, null, null)).id();
        long t1 = tanks.save(new FuelTank("T1", petrol, new BigDecimal("20000"), new BigDecimal("2000"))).id();
        n1 = nozzles.save(new FuelNozzle(d1, 1, t1, new BigDecimal("1000"))).id();
        service = new DefaultMeterReadingService(readings, new InMemoryShiftRepository(), nozzles, dispensers, tanks,
                TransactionOperations.passThrough(), audit, clock);
    }

    private static BigDecimal l(String value) {
        return new BigDecimal(value);
    }

    private MeterReadingResponse open(long shiftId, LocalDate day, String opening) {
        return service.open(ATTENDANT, n1, new MeterReadingRequests.Open(shiftId, day, l(opening)), METADATA);
    }

    private MeterReadingResponse close(long readingId, String closing) {
        clock.advance(Duration.ofHours(1));
        return service.close(ATTENDANT, readingId, new MeterReadingRequests.Close(l(closing)), METADATA);
    }

    private BigDecimal meter() {
        return nozzles.findById(n1).orElseThrow().currentMeterReading();
    }

    private AuditEvent lastEvent() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("open: today's running shift by default, continuing from the meter (no gap), audited; the meter moves to the opening")
    void open() {
        MeterReadingResponse reading = open(InMemoryShiftRepository.MORNING.id(), null, "1000");

        assertEquals(DAY, reading.readingDate());
        assertEquals("Morning", reading.shiftName());
        assertEquals("D1-N1", reading.nozzleLabel());
        assertEquals("OPEN", reading.status());
        assertEquals(l("1000.000"), reading.previousReading());
        assertEquals(l("0.000"), reading.openingGapLitres());
        assertNull(reading.dispensedLitres());
        assertEquals(21L, reading.openedBy());
        assertEquals(TEN_AM, reading.openedAt());
        assertEquals("METER_READING_OPENED", lastEvent().action());
        assertEquals("D1-N1", lastEvent().changes().get("nozzle"));
    }

    @Test
    @DisplayName("an opening ahead of the meter records the gap, moves the meter and shows up as a discrepancy")
    void gap() {
        MeterReadingResponse reading = open(InMemoryShiftRepository.MORNING.id(), DAY, "1012.5");

        assertEquals(l("12.500"), reading.openingGapLitres());
        assertEquals(l("1012.500"), meter());
        assertEquals(List.of(reading.id()), service.discrepancies(DAY, DAY, DEFAULT).content().stream()
                .map(MeterReadingResponse::id).toList());
    }

    @Test
    @DisplayName("an opening behind the meter is METER_BEHIND and writes nothing")
    void behind() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> open(1, DAY, "999.999"));

        assertEquals("METER_BEHIND", e.errorCode());
        assertTrue(e.getMessage().contains("1000.000"), e.getMessage());
        assertTrue(readings.all().isEmpty());
        assertEquals(l("1000.000"), meter());
    }

    @Test
    @DisplayName("one open reading per nozzle (READING_ALREADY_OPEN) and one reading per nozzle and shift (409 duplicate)")
    void oneAtATime() {
        long morning = open(1, DAY, "1000").id();

        assertEquals("READING_ALREADY_OPEN", assertThrows(BusinessRuleException.class, () -> open(1, DAY.minusDays(1), "1000"))
                .errorCode());
        close(morning, "1400");
        assertThrows(DuplicateResourceException.class, () -> open(1, DAY, "1400"));
    }

    @Test
    @DisplayName("unknown nozzle 404, unknown shift 422 on shiftId, a nozzle that can't dispense 409")
    void notOpenable() {
        assertThrows(ResourceNotFoundException.class,
                () -> service.open(ATTENDANT, 99, new MeterReadingRequests.Open(1L, DAY, l("0")), METADATA));
        ValidationException shift = assertThrows(ValidationException.class, () -> open(99, DAY, "1000"));
        assertEquals("shiftId", shift.fieldErrors().get(0).field());

        FuelNozzle nozzle = nozzles.findById(n1).orElseThrow();
        nozzle.changeStatus(NozzleStatus.MAINTENANCE);
        nozzles.save(nozzle);
        assertEquals("NOZZLE_NOT_IN_SERVICE", assertThrows(BusinessRuleException.class, () -> open(1, DAY, "1000")).errorCode());
    }

    @Test
    @DisplayName("a shift can be recorded from its start minus the grace minutes; not earlier, so not on future days")
    void shiftStarted() {
        BusinessRuleException early = assertThrows(BusinessRuleException.class, () -> open(InMemoryShiftRepository.EVENING.id(), DAY, "1000"));
        assertEquals("SHIFT_NOT_STARTED", early.errorCode());
        assertTrue(early.getMessage().contains("2026-12-04T13:50"), early.getMessage());
        assertEquals("SHIFT_NOT_STARTED", assertThrows(BusinessRuleException.class, () -> open(1, DAY.plusDays(1), "1000")).errorCode());

        clock.set(Instant.parse("2026-12-04T08:20:00Z"));   // 13:50 in India: exactly the grace window
        assertEquals("Evening", open(InMemoryShiftRepository.EVENING.id(), DAY, "1000").shiftName());
    }

    @Test
    @DisplayName("late entries for past shifts are fine")
    void backdated() {
        assertEquals(DAY.minusDays(2), open(InMemoryShiftRepository.NIGHT.id(), DAY.minusDays(2), "1000").readingDate());
    }

    @Test
    @DisplayName("at 01:30 on the 5th, the running night shift is the 4th's")
    void nightShiftDefaultDate() {
        clock.set(Instant.parse("2026-12-04T20:00:00Z"));   // 01:30 on 5 Dec in India

        assertEquals(DAY, open(InMemoryShiftRepository.NIGHT.id(), null, "1000").readingDate());
    }

    @Test
    @DisplayName("close: dispensed = closing - opening, the meter moves on, audited; the next shift continues without a gap")
    void close() {
        long morning = open(1, DAY, "1000").id();

        MeterReadingResponse closed = close(morning, "1450.125");

        assertEquals("CLOSED", closed.status());
        assertEquals(l("450.125"), closed.dispensedLitres());
        assertEquals(21L, closed.closedBy());
        assertEquals(l("1450.125"), meter());
        assertEquals(Map.of("closingReading", l("1450.125"), "dispensedLitres", l("450.125")), lastEvent().changes());

        clock.set(Instant.parse("2026-12-04T08:30:00Z"));
        assertEquals(l("0.000"), open(InMemoryShiftRepository.EVENING.id(), DAY, "1450.125").openingGapLitres());
    }

    @Test
    @DisplayName("closing twice is READING_CLOSED; closing below the opening is CLOSING_BELOW_OPENING; unknown is 404")
    void closeErrors() {
        long morning = open(1, DAY, "1000").id();

        assertEquals("CLOSING_BELOW_OPENING", assertThrows(BusinessRuleException.class, () -> close(morning, "999.999")).errorCode());
        close(morning, "1100");
        assertEquals("READING_CLOSED", assertThrows(BusinessRuleException.class, () -> close(morning, "1200")).errorCode());
        assertThrows(ResourceNotFoundException.class, () -> close(99, "1"));
        assertEquals(l("1100.000"), meter());
    }

    @Test
    @DisplayName("a manager corrects the latest reading; the meter follows (even backwards); audited with the reason")
    void correct() {
        long morning = open(1, DAY, "1000").id();
        close(morning, "1540");   // typed 1540 for 1450

        MeterReadingResponse corrected = service.correct(MANAGER, morning,
                new MeterReadingRequests.Correct(null, l("1450"), "  Typo: digits swapped  "), METADATA);

        assertEquals(l("450.000"), corrected.dispensedLitres());
        assertEquals(l("1450.000"), meter());
        AuditEvent event = lastEvent();
        assertEquals("METER_READING_CORRECTED", event.action());
        assertEquals(9L, event.actorUserId());
        assertEquals("Typo: digits swapped", event.changes().get("reason"));
        assertEquals(Map.of("openingReading", l("1000.000"), "closingReading", l("1540.000")), event.changes().get("before"));
        assertEquals(Map.of("openingReading", l("1000.000"), "closingReading", l("1450.000")), event.changes().get("after"));
    }

    @Test
    @DisplayName("corrections: only the latest reading, no closing value for an open one, still counting up")
    void correctionRules() {
        long morning = open(1, DAY, "1000").id();
        close(morning, "1400");
        clock.set(Instant.parse("2026-12-04T08:30:00Z"));
        long evening = open(InMemoryShiftRepository.EVENING.id(), DAY, "1400").id();

        assertEquals("READING_NOT_LATEST", assertThrows(BusinessRuleException.class, () -> service.correct(MANAGER, morning,
                new MeterReadingRequests.Correct(null, l("1390"), "Typo"), METADATA)).errorCode());
        assertEquals("READING_NOT_CLOSED", assertThrows(BusinessRuleException.class, () -> service.correct(MANAGER, evening,
                new MeterReadingRequests.Correct(null, l("1500"), "Typo"), METADATA)).errorCode());
        assertEquals("METER_BEHIND", assertThrows(BusinessRuleException.class, () -> service.correct(MANAGER, evening,
                new MeterReadingRequests.Correct(l("1399"), null, "Typo"), METADATA)).errorCode());

        MeterReadingResponse fixed = service.correct(MANAGER, evening, new MeterReadingRequests.Correct(l("1400.5"), null, "Re-read"),
                METADATA);
        assertEquals(l("0.500"), fixed.openingGapLitres());
        assertEquals(l("1400.500"), meter());
        close(evening, "1600");
        assertEquals("CLOSING_BELOW_OPENING", assertThrows(BusinessRuleException.class, () -> service.correct(MANAGER, evening,
                new MeterReadingRequests.Correct(l("1700"), null, "Typo"), METADATA)).errorCode());
    }

    @Test
    @DisplayName("lists: search by shift, days and status; a nozzle's history (404 for an unknown nozzle); from after to is 400")
    void lists() {
        long earlier = open(InMemoryShiftRepository.NIGHT.id(), DAY.minusDays(1), "1000").id();
        clock.advance(Duration.ofMinutes(1));
        close(earlier, "1100");
        long morning = open(1, DAY, "1100").id();

        assertEquals(List.of(morning, earlier), service.forNozzle(n1, null, null, DEFAULT).content().stream()
                .map(MeterReadingResponse::id).toList());
        assertEquals(List.of(morning), service.search(null, 1L, DAY, DAY, MeterReadingStatus.OPEN, DEFAULT).content().stream()
                .map(MeterReadingResponse::id).toList());
        assertEquals(List.of(earlier), service.search(null, null, null, null, MeterReadingStatus.CLOSED, DEFAULT).content().stream()
                .map(MeterReadingResponse::id).toList());
        assertEquals("Night", service.get(earlier).shiftName());
        assertThrows(ResourceNotFoundException.class, () -> service.forNozzle(99, null, null, DEFAULT));
        assertThrows(BadRequestException.class, () -> service.search(null, null, DAY, DAY.minusDays(1), null, DEFAULT));
        assertTrue(service.discrepancies(null, null, DEFAULT).content().isEmpty());
        assertEquals(List.of("Morning", "Evening", "Night"), service.shifts().stream().map(s -> s.name()).toList());
    }
}
