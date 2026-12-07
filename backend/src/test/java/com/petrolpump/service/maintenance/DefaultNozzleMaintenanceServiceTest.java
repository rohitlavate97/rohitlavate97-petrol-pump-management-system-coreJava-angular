package com.petrolpump.service.maintenance;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceResponse;
import com.petrolpump.dto.maintenance.NozzleMaintenanceSummaryResponse;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.maintenance.InMemoryNozzleMaintenanceRepository;
import com.petrolpump.repository.maintenance.NozzleMaintenanceRepository;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.tank.DefaultFuelTankService;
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
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultNozzleMaintenanceServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z"); // 11:30 IST on 2026-12-07
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(1, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "127.0.0.1", "test");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, NozzleMaintenanceRepository.SORT_FIELDS.defaultSort());

    private InMemoryFuelNozzleRepository nozzles;
    private InMemoryNozzleMaintenanceRepository maintenanceLogs;
    private RecordingAuditLogger audit;
    private DefaultNozzleService nozzleService;
    private DefaultNozzleMaintenanceService service;
    private AtomicBoolean openReading;
    private long d1;
    private long n1;
    private long n2;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, IST);
        openReading = new AtomicBoolean(false);
        nozzles = new InMemoryFuelNozzleRepository(clock).openReadingWhen(id -> openReading.get() && id == n1);
        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock);
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        maintenanceLogs = InMemoryNozzleMaintenanceRepository.withNozzles(clock, nozzles);
        audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();

        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        d1 = new DefaultDispenserService(dispensers, tx, audit)
                .create(ADMIN, new DispenserRequests.Create("D1", "Front", null, null, null), METADATA).id();
        long t1 = new DefaultFuelTankService(tanks, new InMemoryStockLedgerRepository(), categories, tx, audit, clock)
                .create(ADMIN, new FuelTankRequests.Create("T1", petrol, new BigDecimal("20000"), new BigDecimal("2000"), null),
                        METADATA).id();
        nozzleService = new DefaultNozzleService(nozzles, dispensers, tanks, categories, tx, audit);
        n1 = nozzleService.create(ADMIN, d1, new NozzleRequests.Create(1, t1, new BigDecimal("1000")), METADATA).id();
        n2 = nozzleService.create(ADMIN, d1, new NozzleRequests.Create(2, t1, new BigDecimal("2000")), METADATA).id();
        service = new DefaultNozzleMaintenanceService(maintenanceLogs, nozzles, dispensers, tx, audit, clock);
    }

    private AuditEvent lastEvent() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("start takes an active nozzle out of service, refuses while a reading is open, and prevents double-open")
    void startAndGuards() {
        openReading.set(true);
        BusinessRuleException readingOpen = assertThrows(BusinessRuleException.class,
                () -> service.start(MANAGER, n1, new NozzleMaintenanceRequests.Start("REPAIR", "Leaky valve", null, null), METADATA));
        assertEquals("READING_OPEN", readingOpen.errorCode());
        openReading.set(false);

        NozzleMaintenanceResponse started = service.start(MANAGER, n1,
                new NozzleMaintenanceRequests.Start("CALIBRATION", "W&M check", NOW.minusSeconds(3600), "Weights & Measures"),
                METADATA);

        assertEquals("D1-N1", started.nozzleLabel());
        assertEquals("IN_PROGRESS", started.status());
        assertNull(started.duration());
        assertEquals(NozzleStatus.MAINTENANCE, nozzles.findById(n1).orElseThrow().status());
        assertFalse(nozzleService.get(n1).canDispense());
        assertEquals("NOZZLE_MAINTENANCE_STARTED", lastEvent().action());

        BusinessRuleException alreadyOpen = assertThrows(BusinessRuleException.class,
                () -> service.start(MANAGER, n1, new NozzleMaintenanceRequests.Start("REPAIR", "Second log", null, null), METADATA));
        assertEquals("MAINTENANCE_ALREADY_OPEN", alreadyOpen.errorCode());
    }

    @Test
    @DisplayName("complete computes duration, saves cost, and returns nozzle to ACTIVE or keeps it in MAINTENANCE")
    void complete() {
        NozzleMaintenanceResponse started = service.start(MANAGER, n1,
                new NozzleMaintenanceRequests.Start("REPAIR", "Hose replacement", NOW.minus(Duration.ofMinutes(90)), "Ramesh"),
                METADATA);

        assertEquals("INVALID_COMPLETION_TIME", assertThrows(BusinessRuleException.class, () -> service.complete(MANAGER, started.id(),
                new NozzleMaintenanceRequests.Complete(new BigDecimal("500"), NOW.minus(Duration.ofMinutes(91)), null, null, true),
                METADATA)).errorCode());

        NozzleMaintenanceResponse done = service.complete(MANAGER, started.id(),
                new NozzleMaintenanceRequests.Complete(new BigDecimal("850.5"), NOW, null, "New hose fitted", true),
                METADATA);

        assertEquals("COMPLETED", done.status());
        assertEquals(Duration.ofMinutes(90), done.duration());
        assertEquals(90L, done.durationMinutes());
        assertEquals(new BigDecimal("850.50"), done.cost());
        assertEquals("Ramesh", done.performedBy());
        assertEquals(NozzleStatus.ACTIVE, nozzles.findById(n1).orElseThrow().status());
        assertEquals("NOZZLE_MAINTENANCE_COMPLETED", lastEvent().action());

        assertEquals("MAINTENANCE_NOT_OPEN", assertThrows(BusinessRuleException.class, () -> service.complete(MANAGER, started.id(),
                new NozzleMaintenanceRequests.Complete(BigDecimal.ZERO, NOW, null, null, true), METADATA)).errorCode());

        NozzleMaintenanceResponse second = service.start(MANAGER, n1,
                new NozzleMaintenanceRequests.Start("INSPECTION", "Pressure check", NOW.minusSeconds(600), null), METADATA);
        NozzleMaintenanceResponse keptOut = service.complete(MANAGER, second.id(),
                new NozzleMaintenanceRequests.Complete(null, NOW, "Suresh", "Needs new valve", false), METADATA);

        assertEquals(new BigDecimal("0.00"), keptOut.cost());
        assertEquals(NozzleStatus.MAINTENANCE, nozzles.findById(n1).orElseThrow().status());
    }

    @Test
    @DisplayName("cancel excludes aborted work from totals and optionally returns the nozzle to service")
    void cancel() {
        NozzleMaintenanceResponse opened = service.start(MANAGER, n1,
                new NozzleMaintenanceRequests.Start("CLEANING", "Filter clean", NOW.minusSeconds(300), null), METADATA);

        NozzleMaintenanceResponse cancelled = service.cancel(MANAGER, opened.id(),
                new NozzleMaintenanceRequests.Cancel("Selected wrong nozzle", true), METADATA);

        assertEquals("CANCELLED", cancelled.status());
        assertEquals("Selected wrong nozzle", cancelled.notes());
        assertNull(cancelled.duration());
        assertNull(cancelled.cost());
        assertEquals(NozzleStatus.ACTIVE, nozzles.findById(n1).orElseThrow().status());
        assertEquals("NOZZLE_MAINTENANCE_CANCELLED", lastEvent().action());
    }

    @Test
    @DisplayName("history and duration/cost summaries respect business-zone dates, filters, and unknown ids")
    void historyAndSummaries() {
        // 2026-12-06 18:30Z is 2026-12-07 00:00 IST
        Instant dec6Ist = Instant.parse("2026-12-06T12:00:00Z"); // 17:30 IST on Dec 6
        Instant dec7Ist = Instant.parse("2026-12-06T18:30:00Z"); // 00:00 IST on Dec 7

        NozzleMaintenanceResponse old = service.start(MANAGER, n1,
                new NozzleMaintenanceRequests.Start("REPAIR", "Old seal", dec6Ist, "Ramesh"), METADATA);
        service.complete(MANAGER, old.id(),
                new NozzleMaintenanceRequests.Complete(new BigDecimal("400"), dec6Ist.plusSeconds(1800), null, null, true), METADATA);

        NozzleMaintenanceResponse recent = service.start(MANAGER, n1,
                new NozzleMaintenanceRequests.Start("CALIBRATION", "Today calibration", dec7Ist, "W&M"), METADATA);
        service.complete(MANAGER, recent.id(),
                new NozzleMaintenanceRequests.Complete(new BigDecimal("600.25"), dec7Ist.plusSeconds(3600), null, null, true), METADATA);

        service.start(MANAGER, n2,
                new NozzleMaintenanceRequests.Start("INSPECTION", "Ongoing check", NOW.minusSeconds(600), null), METADATA);

        LocalDate dec7 = LocalDate.of(2026, 12, 7);
        assertEquals(List.of(recent.id()), service.forNozzle(n1, dec7, dec7, null, null, DEFAULT)
                .content().stream().map(NozzleMaintenanceResponse::id).toList());
        assertEquals(2, service.search(null, d1, dec7, dec7, null, null, DEFAULT).content().size());
        assertEquals(1, service.search(null, null, null, null, MaintenanceType.REPAIR, MaintenanceStatus.COMPLETED, DEFAULT)
                .content().size());

        NozzleMaintenanceSummaryResponse sumN1 = service.summarizeNozzle(n1, null, null);
        assertEquals("D1-N1", sumN1.nozzleLabel());
        assertEquals(2, sumN1.completedCount());
        assertEquals(Duration.ofMinutes(90), sumN1.totalDuration());
        assertEquals(90L, sumN1.totalDurationMinutes());
        assertEquals(new BigDecimal("1000.25"), sumN1.totalCost());

        List<NozzleMaintenanceSummaryResponse> across = service.summarizeAcrossNozzles(d1, dec7, dec7);
        assertEquals(2, across.size());
        assertEquals(n1, across.get(0).nozzleId());
        assertEquals(new BigDecimal("600.25"), across.get(0).totalCost());
        assertEquals(1, across.get(1).inProgressCount());
        assertEquals(new BigDecimal("0.00"), across.get(1).totalCost());

        assertThrows(BadRequestException.class, () -> service.search(null, null, dec7, dec7.minusDays(1), null, null, DEFAULT));
        assertThrows(ResourceNotFoundException.class, () -> service.forNozzle(99, null, null, null, null, DEFAULT));
        assertThrows(ResourceNotFoundException.class, () -> service.summarizeNozzle(99, null, null));
        assertThrows(ResourceNotFoundException.class, () -> service.get(99));
    }
}
