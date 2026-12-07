package com.petrolpump.service.nozzle;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.nozzle.NozzleResponse;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.FuelNozzleRepository;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.tank.DefaultFuelTankService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultNozzleServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-04T04:30:00Z");
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");
    private static final PageRequest DEFAULT_PAGE = new PageRequest(0, 20, FuelNozzleRepository.SORT_FIELDS.defaultSort());

    private InMemoryFuelNozzleRepository nozzles;
    private RecordingAuditLogger audit;
    private DefaultDispenserService dispenserService;
    private DefaultFuelTankService tankService;
    private DefaultNozzleService service;
    private long d1;
    private long d2;
    private long petrolTank;
    private long dieselTank;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        nozzles = new InMemoryFuelNozzleRepository(clock);
        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock)
                .inUseWhen(id -> !nozzles.findByDispenser(id).isEmpty());
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock)
                .inUseWhen(id -> nozzles.findAll().stream().anyMatch(n -> n.tankId() == id));
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();
        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        long diesel = categories.save(new FuelCategory("DIESEL", "Diesel", null, new BigDecimal("92.35"))).id();
        dispenserService = new DefaultDispenserService(dispensers, tx, audit);
        tankService = new DefaultFuelTankService(tanks, new InMemoryStockLedgerRepository(), categories, tx, audit, clock);
        service = new DefaultNozzleService(nozzles, dispensers, tanks, categories, tx, audit);
        d1 = dispenserService.create(ADMIN, new DispenserRequests.Create("D1", "Front", null, null, null), METADATA).id();
        d2 = dispenserService.create(ADMIN, new DispenserRequests.Create("D2", "Rear", null, null, null), METADATA).id();
        petrolTank = tank("T1", petrol);
        dieselTank = tank("T2", diesel);
    }

    private long tank(String number, long fuel) {
        return tankService.create(ADMIN, new FuelTankRequests.Create(number, fuel, new BigDecimal("20000"), new BigDecimal("2000"),
                new BigDecimal("5000")), METADATA).id();
    }

    private NozzleResponse fit(long dispenserId, int number, long tankId) {
        return service.create(ADMIN, dispenserId, new NozzleRequests.Create(number, tankId, null), METADATA);
    }

    private AuditEvent lastEvent() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("create: labelled by dispenser and number, sells the tank's fuel, totalizer at the opening reading, audited")
    void create() {
        NozzleResponse nozzle = service.create(ADMIN, d1, new NozzleRequests.Create(2, petrolTank, new BigDecimal("125430.5")), METADATA);

        assertEquals("D1-N2", nozzle.label());
        assertEquals("D1", nozzle.dispenserCode());
        assertEquals("T1", nozzle.tankNumber());
        assertEquals("PETROL", nozzle.fuelCategoryCode());
        assertEquals(new BigDecimal("125430.500"), nozzle.openingMeterReading());
        assertEquals(new BigDecimal("125430.500"), nozzle.currentMeterReading());
        assertEquals("ACTIVE", nozzle.status());
        assertTrue(nozzle.canDispense());
        assertEquals("NOZZLE_CREATED", lastEvent().action());
        assertEquals("D1-N2", lastEvent().changes().get("label"));
        assertEquals("T1", lastEvent().changes().get("tankNumber"));
    }

    @Test
    @DisplayName("canDispense needs the nozzle, its dispenser and its tank all in service")
    void canDispense() {
        long id = fit(d1, 1, petrolTank).id();

        dispenserService.changeStatus(ADMIN, d1, DispenserStatus.MAINTENANCE, METADATA);
        assertFalse(service.get(id).canDispense(), "dispenser under maintenance");
        dispenserService.changeStatus(ADMIN, d1, DispenserStatus.ACTIVE, METADATA);

        tankService.changeStatus(ADMIN, petrolTank, TankStatus.MAINTENANCE, METADATA);
        assertFalse(service.get(id).canDispense(), "tank under maintenance");
        tankService.changeStatus(ADMIN, petrolTank, TankStatus.ACTIVE, METADATA);

        assertFalse(service.changeStatus(ADMIN, id, NozzleStatus.INACTIVE, METADATA).canDispense(), "nozzle inactive");
        assertTrue(service.changeStatus(ADMIN, id, NozzleStatus.ACTIVE, METADATA).canDispense());
    }

    @Test
    @DisplayName("fitting: unknown dispenser 404, inactive dispenser 409, unknown tank 422 on tankId, inactive tank 409; nothing written")
    void fittingRules() {
        dispenserService.changeStatus(ADMIN, d2, DispenserStatus.INACTIVE, METADATA);
        tankService.changeStatus(ADMIN, dieselTank, TankStatus.INACTIVE, METADATA);
        int events = audit.events().size();

        assertThrows(ResourceNotFoundException.class, () -> fit(99, 1, petrolTank));
        assertEquals("DISPENSER_INACTIVE", assertThrows(BusinessRuleException.class, () -> fit(d2, 1, petrolTank)).errorCode());
        ValidationException unknownTank = assertThrows(ValidationException.class, () -> fit(d1, 1, 99));
        assertEquals("tankId", unknownTank.fieldErrors().get(0).field());
        assertEquals("TANK_INACTIVE", assertThrows(BusinessRuleException.class, () -> fit(d1, 1, dieselTank)).errorCode());

        assertEquals(0, nozzles.count());
        assertEquals(events, audit.events().size());
    }

    @Test
    @DisplayName("a dispenser or tank under maintenance can still be fitted (the nozzle just doesn't sell yet)")
    void fitDuringMaintenance() {
        dispenserService.changeStatus(ADMIN, d1, DispenserStatus.MAINTENANCE, METADATA);
        tankService.changeStatus(ADMIN, petrolTank, TankStatus.MAINTENANCE, METADATA);

        assertFalse(fit(d1, 1, petrolTank).canDispense());
    }

    @Test
    @DisplayName("a number is unique on its dispenser (409 naming the label); other dispensers may reuse it")
    void numbers() {
        fit(d1, 1, petrolTank);

        DuplicateResourceException e = assertThrows(DuplicateResourceException.class, () -> fit(d1, 1, dieselTank));

        assertTrue(e.getMessage().contains("D1-N1"), e.getMessage());
        fit(d2, 1, petrolTank);
        assertEquals(2, nozzles.count());
    }

    @Test
    @DisplayName("a unique-index violation that slips past the pre-check (a race) is the same 409")
    void raceOnUniqueIndex() {
        InMemoryFuelNozzleRepository racing = new InMemoryFuelNozzleRepository(Clock.fixed(NOW, ZoneOffset.UTC)) {
            @Override
            public boolean existsByNumber(long dispenserId, int nozzleNumber, Long excludingId) {
                return false;
            }
        };
        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(Clock.fixed(NOW, ZoneOffset.UTC));
        long d = dispensers.save(new Dispenser("D9", "Race", null, null, null)).id();
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(Clock.fixed(NOW, ZoneOffset.UTC));
        long t = tanks.save(new FuelTank("T9", 1, new BigDecimal("1000"), BigDecimal.ZERO)).id();
        DefaultNozzleService racy = new DefaultNozzleService(racing, dispensers, tanks, new InMemoryFuelCategoryRepository(
                Clock.fixed(NOW, ZoneOffset.UTC)), TransactionOperations.passThrough(), audit);
        racy.create(ADMIN, d, new NozzleRequests.Create(1, t, null), METADATA);

        assertThrows(DuplicateResourceException.class, () -> racy.create(ADMIN, d, new NozzleRequests.Create(1, t, null), METADATA));
    }

    @Test
    @DisplayName("lists: a dispenser's nozzles by number (404 for an unknown dispenser); search by tank and status")
    void lists() {
        fit(d1, 3, petrolTank);
        fit(d1, 1, dieselTank);
        long d2n1 = fit(d2, 1, petrolTank).id();
        service.changeStatus(ADMIN, d2n1, NozzleStatus.MAINTENANCE, METADATA);

        assertEquals(List.of("D1-N1", "D1-N3"), service.listForDispenser(d1).stream().map(NozzleResponse::label).toList());
        assertThrows(ResourceNotFoundException.class, () -> service.listForDispenser(99));
        assertEquals(List.of("D1-N1", "D1-N3", "D2-N1"), service.search(null, null, null, DEFAULT_PAGE).content().stream()
                .map(NozzleResponse::label).toList());
        assertEquals(List.of("D1-N3", "D2-N1"), service.search(null, petrolTank, null, DEFAULT_PAGE).content().stream()
                .map(NozzleResponse::label).toList());
        assertEquals(List.of("D2-N1"), service.search(null, null, NozzleStatus.MAINTENANCE, DEFAULT_PAGE).content().stream()
                .map(NozzleResponse::label).toList());
    }

    @Test
    @DisplayName("update: renumbering an active nozzle is fine; a taken number is 409; audited before and after")
    void renumber() {
        long id = fit(d1, 1, petrolTank).id();
        fit(d1, 2, petrolTank);

        assertEquals("D1-N5", service.update(ADMIN, id, new NozzleRequests.Update(5, petrolTank), METADATA).label());
        assertEquals(Map.of("before", Map.of("nozzleNumber", 1, "tankId", petrolTank),
                "after", Map.of("nozzleNumber", 5, "tankId", petrolTank)), lastEvent().changes());
        assertThrows(DuplicateResourceException.class, () -> service.update(ADMIN, id, new NozzleRequests.Update(2, petrolTank), METADATA));
        assertEquals(5, service.get(id).nozzleNumber());
    }

    @Test
    @DisplayName("moving to another tank needs the nozzle out of service (NOZZLE_ACTIVE); then it sells the new tank's fuel")
    void moveTank() {
        long id = fit(d1, 1, petrolTank).id();

        BusinessRuleException active = assertThrows(BusinessRuleException.class,
                () -> service.update(ADMIN, id, new NozzleRequests.Update(1, dieselTank), METADATA));
        assertEquals("NOZZLE_ACTIVE", active.errorCode());
        assertEquals("T1", service.get(id).tankNumber());

        service.changeStatus(ADMIN, id, NozzleStatus.MAINTENANCE, METADATA);
        NozzleResponse moved = service.update(ADMIN, id, new NozzleRequests.Update(1, dieselTank), METADATA);

        assertEquals("T2", moved.tankNumber());
        assertEquals("DIESEL", moved.fuelCategoryCode());
    }

    @Test
    @DisplayName("moving to an unknown tank is 422, to an inactive tank 409; unknown nozzles are 404")
    void moveErrors() {
        long id = fit(d1, 1, petrolTank).id();
        service.changeStatus(ADMIN, id, NozzleStatus.INACTIVE, METADATA);
        tankService.changeStatus(ADMIN, dieselTank, TankStatus.INACTIVE, METADATA);

        assertThrows(ValidationException.class, () -> service.update(ADMIN, id, new NozzleRequests.Update(1, 99L), METADATA));
        assertEquals("TANK_INACTIVE", assertThrows(BusinessRuleException.class,
                () -> service.update(ADMIN, id, new NozzleRequests.Update(1, dieselTank), METADATA)).errorCode());
        assertThrows(ResourceNotFoundException.class, () -> service.get(99));
        assertThrows(ResourceNotFoundException.class, () -> service.update(ADMIN, 99, new NozzleRequests.Update(1, petrolTank), METADATA));
        assertThrows(ResourceNotFoundException.class, () -> service.changeStatus(ADMIN, 99, NozzleStatus.ACTIVE, METADATA));
        assertThrows(ResourceNotFoundException.class, () -> service.delete(ADMIN, 99, METADATA));
    }

    @Test
    @DisplayName("status changes are audited once; repeating is a no-op")
    void status() {
        long id = fit(d1, 1, petrolTank).id();
        int events = audit.events().size();

        service.changeStatus(ADMIN, id, NozzleStatus.MAINTENANCE, METADATA);
        service.changeStatus(ADMIN, id, NozzleStatus.MAINTENANCE, METADATA);

        assertEquals(events + 1, audit.events().size());
        assertEquals(Map.of("before", "ACTIVE", "after", "MAINTENANCE"), lastEvent().changes());
    }

    @Test
    @DisplayName("while a nozzle is fitted, its tank and dispenser can't be deleted; after removing it they can, and its number is free")
    void deleteAndInUse() {
        NozzleResponse nozzle = fit(d1, 1, petrolTank);
        long emptyTank = tank("T3", tankService.get(petrolTank).fuelCategoryId());
        service.changeStatus(ADMIN, nozzle.id(), NozzleStatus.INACTIVE, METADATA);
        service.update(ADMIN, nozzle.id(), new NozzleRequests.Update(1, emptyTank), METADATA);

        assertEquals("RESOURCE_IN_USE", assertThrows(BusinessRuleException.class,
                () -> dispenserService.delete(ADMIN, d1, METADATA)).errorCode());
        assertEquals("RESOURCE_IN_USE", assertThrows(BusinessRuleException.class,
                () -> tankService.update(ADMIN, emptyTank, new FuelTankRequests.Update("T3", tankService.get(dieselTank).fuelCategoryId(),
                        new BigDecimal("20000"), new BigDecimal("2000")), METADATA)).errorCode());

        service.delete(ADMIN, nozzle.id(), METADATA);

        assertEquals("NOZZLE_DELETED", lastEvent().action());
        assertThrows(ResourceNotFoundException.class, () -> service.get(nozzle.id()));
        fit(d1, 1, petrolTank);
        dispenserService.delete(ADMIN, d2, METADATA);
    }

    @Test
    @DisplayName("a nozzle with an open shift reading can't be removed or moved to another tank (READING_OPEN)")
    void openReadingPinsTheNozzle() {
        long id = fit(d1, 1, petrolTank).id();
        nozzles.openReadingWhen(nozzleId -> nozzleId == id);
        service.changeStatus(ADMIN, id, NozzleStatus.MAINTENANCE, METADATA);

        assertEquals("READING_OPEN", assertThrows(BusinessRuleException.class,
                () -> service.update(ADMIN, id, new NozzleRequests.Update(1, dieselTank), METADATA)).errorCode());
        assertEquals("READING_OPEN", assertThrows(BusinessRuleException.class, () -> service.delete(ADMIN, id, METADATA)).errorCode());
        assertEquals("D1-N4", service.update(ADMIN, id, new NozzleRequests.Update(4, petrolTank), METADATA).label(),
                "renumbering stays possible");

        nozzles.openReadingWhen(nozzleId -> false);
        service.delete(ADMIN, id, METADATA);
    }

    @Test
    @DisplayName("a nozzle with open maintenance can't change status or be removed (MAINTENANCE_OPEN)")
    void openMaintenanceGuardsNozzle() {
        long id = fit(d1, 1, petrolTank).id();
        service.changeStatus(ADMIN, id, NozzleStatus.MAINTENANCE, METADATA);
        nozzles.openMaintenanceWhen(nozzleId -> nozzleId == id);

        assertEquals("MAINTENANCE_OPEN", assertThrows(BusinessRuleException.class,
                () -> service.changeStatus(ADMIN, id, NozzleStatus.ACTIVE, METADATA)).errorCode());
        assertEquals("MAINTENANCE_OPEN", assertThrows(BusinessRuleException.class,
                () -> service.delete(ADMIN, id, METADATA)).errorCode());
        assertEquals("T2", service.update(ADMIN, id, new NozzleRequests.Update(1, dieselTank), METADATA).tankNumber(),
                "re-plumbing a nozzle while under maintenance stays allowed");

        nozzles.openMaintenanceWhen(nozzleId -> false);
        assertEquals("ACTIVE", service.changeStatus(ADMIN, id, NozzleStatus.ACTIVE, METADATA).status());
    }
}
