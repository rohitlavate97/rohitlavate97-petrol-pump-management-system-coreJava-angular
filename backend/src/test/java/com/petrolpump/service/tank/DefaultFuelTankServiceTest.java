package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.FuelTankResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultFuelTankServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T04:30:00Z");
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");

    private InMemoryFuelTankRepository tanks;
    private InMemoryStockLedgerRepository ledger;
    private InMemoryFuelCategoryRepository categories;
    private RecordingAuditLogger audit;
    private DefaultFuelTankService service;
    private long petrol;
    private long diesel;

    private static BigDecimal l(String value) {
        return new BigDecimal(value);
    }

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        tanks = new InMemoryFuelTankRepository(clock);
        ledger = new InMemoryStockLedgerRepository();
        categories = new InMemoryFuelCategoryRepository(clock);
        audit = new RecordingAuditLogger();
        petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, l("105.50"))).id();
        diesel = categories.save(new FuelCategory("DIESEL", "Diesel", null, l("92.35"))).id();
        service = new DefaultFuelTankService(tanks, ledger, categories, TransactionOperations.passThrough(), audit, clock);
    }

    private FuelTankResponse createT1(String opening) {
        return service.create(ADMIN, new FuelTankRequests.Create("T1", petrol, l("20000"), l("2000"),
                opening == null ? null : l(opening)), METADATA);
    }

    @Test
    @DisplayName("create: opening stock applied and recorded as the first ledger movement; response shows fuel and fill")
    void create() {
        FuelTankResponse t1 = createT1("5000.5");

        assertEquals(l("5000.500"), t1.currentStockLitres());
        assertEquals("PETROL", t1.fuelCategoryCode());
        assertEquals(l("25.0"), t1.fillPercent());
        assertFalse(t1.lowStock());
        StockMovement opening = ledger.all().get(0);
        assertEquals(StockMovementType.OPENING, opening.type());
        assertEquals(l("5000.500"), opening.quantityLitres());
        assertEquals(l("5000.500"), opening.balanceAfterLitres());
        assertEquals(7L, opening.createdBy());
        assertEquals("TANK_CREATED", audit.events().get(0).action());
    }

    @Test
    @DisplayName("without opening stock a tank starts empty - still with an OPENING row, so the ledger is complete")
    void emptyOpening() {
        FuelTankResponse t1 = createT1(null);

        assertEquals(l("0.000"), t1.currentStockLitres());
        assertTrue(t1.lowStock(), "below the 2000 L threshold");
        assertEquals(1, ledger.all().size());
    }

    @Test
    @DisplayName("invalid references and quantities are 422 on the right field")
    void validation() {
        assertEquals("fuelCategoryId", field(() -> service.create(ADMIN,
                new FuelTankRequests.Create("T1", 999L, l("20000"), l("0"), null), METADATA)));
        assertEquals("openingStockLitres", field(() -> createT1("20000.001")));
        assertEquals("minThresholdLitres", field(() -> service.create(ADMIN,
                new FuelTankRequests.Create("T1", petrol, l("1000"), l("1000"), null), METADATA)));

        FuelCategory inactive = categories.findById(diesel).orElseThrow();
        inactive.deactivate();
        categories.save(inactive);
        assertEquals("fuelCategoryId", field(() -> service.create(ADMIN,
                new FuelTankRequests.Create("T2", diesel, l("1000"), l("0"), null), METADATA)));
        assertTrue(ledger.all().isEmpty(), "nothing was written");
    }

    private static String field(Runnable call) {
        return assertThrows(ValidationException.class, call::run).fieldErrors().get(0).field();
    }

    @Test
    @DisplayName("duplicate tank numbers are 409")
    void duplicate() {
        createT1(null);

        assertThrows(DuplicateResourceException.class, () -> service.create(ADMIN,
                new FuelTankRequests.Create("t1", diesel, l("1000"), l("0"), null), METADATA));
    }

    @Test
    @DisplayName("update: capacity can't go below the stock (409); the fuel only changes while empty (409)")
    void updateRules() {
        long id = createT1("8000").id();

        BusinessRuleException capacity = assertThrows(BusinessRuleException.class, () -> service.update(ADMIN, id,
                new FuelTankRequests.Update("T1", petrol, l("7999.999"), l("1000")), METADATA));
        BusinessRuleException fuel = assertThrows(BusinessRuleException.class, () -> service.update(ADMIN, id,
                new FuelTankRequests.Update("T1", diesel, l("20000"), l("2000")), METADATA));

        assertEquals("CAPACITY_BELOW_STOCK", capacity.errorCode());
        assertEquals("TANK_NOT_EMPTY", fuel.errorCode());
    }

    @Test
    @DisplayName("update can shrink capacity together with the threshold in one request")
    void shrinkWithThreshold() {
        long id = createT1("1000").id();

        FuelTankResponse updated = service.update(ADMIN, id, new FuelTankRequests.Update("T1-PET", petrol, l("5000"), l("500")), METADATA);

        assertEquals(l("5000.000"), updated.capacityLitres());
        assertEquals(l("500.000"), updated.minThresholdLitres());
        assertEquals("T1-PET", updated.tankNumber());
        AuditEvent event = audit.events().get(audit.events().size() - 1);
        assertEquals("TANK_UPDATED", event.action());
    }

    @Test
    @DisplayName("an empty tank may switch fuel")
    void switchFuelWhenEmpty() {
        long id = createT1(null).id();

        assertEquals("DIESEL", service.update(ADMIN, id, new FuelTankRequests.Update("T1", diesel, l("20000"), l("2000")),
                METADATA).fuelCategoryCode());
    }

    @Test
    @DisplayName("delete: refused while fuel remains; allowed when empty; then 404; the category is in use until then")
    void delete() {
        long full = createT1("100").id();
        assertEquals("TANK_NOT_EMPTY", assertThrows(BusinessRuleException.class,
                () -> service.delete(ADMIN, full, METADATA)).errorCode());

        long empty = service.create(ADMIN, new FuelTankRequests.Create("T2", diesel, l("1000"), l("0"), null), METADATA).id();
        service.delete(ADMIN, empty, METADATA);

        assertThrows(ResourceNotFoundException.class, () -> service.get(empty));
    }

    @Test
    @DisplayName("a tank feeding a live nozzle can neither change its fuel nor be deleted (RESOURCE_IN_USE)")
    void inUseByNozzles() {
        InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(Clock.fixed(NOW, ZoneOffset.UTC));
        tanks.inUseWhen(id -> nozzles.findAll().stream().anyMatch(n -> n.tankId() == id));
        long id = createT1(null).id();
        FuelNozzle nozzle = nozzles.save(new FuelNozzle(1, 1, id, null));

        BusinessRuleException fuel = assertThrows(BusinessRuleException.class, () -> service.update(ADMIN, id,
                new FuelTankRequests.Update("T1", diesel, l("20000"), l("2000")), METADATA));
        BusinessRuleException delete = assertThrows(BusinessRuleException.class, () -> service.delete(ADMIN, id, METADATA));

        assertEquals("RESOURCE_IN_USE", fuel.errorCode());
        assertEquals("RESOURCE_IN_USE", delete.errorCode());
        assertEquals("PETROL", service.get(id).fuelCategoryCode());
        assertEquals("T1-B", service.update(ADMIN, id, new FuelTankRequests.Update("T1-B", petrol, l("20000"), l("2000")),
                METADATA).tankNumber(), "other edits stay possible");

        nozzles.deleteById(nozzle.id());
        service.delete(ADMIN, id, METADATA);
    }

    @Test
    @DisplayName("status changes are audited; repeating is a no-op")
    void status() {
        long id = createT1(null).id();
        int before = audit.events().size();

        assertEquals("MAINTENANCE", service.changeStatus(ADMIN, id, TankStatus.MAINTENANCE, METADATA).status());
        service.changeStatus(ADMIN, id, TankStatus.MAINTENANCE, METADATA);

        assertEquals(before + 1, audit.events().size());
    }

    @Test
    @DisplayName("list resolves fuel names and filters")
    void list() {
        createT1(null);
        service.create(ADMIN, new FuelTankRequests.Create("T2", diesel, l("1000"), l("0"), null), METADATA);
        PageRequest page = new PageRequest(0, 10, Sort.by(Sort.Order.asc("tankNumber")));

        List<FuelTankResponse> dieselTanks = service.list(null, diesel, null, page).content();

        assertEquals(1, dieselTanks.size());
        assertEquals("Diesel", dieselTanks.get(0).fuelCategoryName());
    }
}
