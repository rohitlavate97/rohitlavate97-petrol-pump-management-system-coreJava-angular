package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.LowStockTankResponse;
import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.dto.tank.StockMovementResponse;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultStockMovementServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T04:30:00Z");
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(9, "asha.k", Set.of(RoleCode.MANAGER));
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");

    private static final PageRequest NEWEST_FIRST = new PageRequest(0, 20, StockLedgerRepository.SORT_FIELDS.defaultSort());

    private InMemoryFuelTankRepository tanks;
    private InMemoryFuelCategoryRepository categories;
    private InMemoryStockLedgerRepository ledger;
    private RecordingAuditLogger audit;
    private DefaultFuelTankService tankService;
    private DefaultStockMovementService service;
    private long t1;

    private static BigDecimal l(String value) {
        return new BigDecimal(value);
    }

    private static StockMovementRequests.Adjust gain(String litres) {
        return new StockMovementRequests.Adjust("GAIN", l(litres), "Dip reading higher than book stock");
    }

    private static StockMovementRequests.Adjust loss(String litres) {
        return new StockMovementRequests.Adjust("LOSS", l(litres), "Evaporation loss found at morning dip");
    }

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        tanks = new InMemoryFuelTankRepository(clock);
        ledger = new InMemoryStockLedgerRepository();
        categories = new InMemoryFuelCategoryRepository(clock);
        audit = new RecordingAuditLogger();
        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, l("105.50"))).id();
        tankService = new DefaultFuelTankService(tanks, ledger, categories, TransactionOperations.passThrough(), audit, clock);
        service = new DefaultStockMovementService(tanks, ledger, categories, TransactionOperations.passThrough(), audit, clock);
        // 10 000 L tank, threshold 1 000 L, opening 5 000 L.
        t1 = tankService.create(ADMIN, new FuelTankRequests.Create("T1", petrol, l("10000"), l("1000"), l("5000")), METADATA).id();
    }

    private BigDecimal stock() {
        return tanks.findById(t1).orElseThrow().currentStockLitres();
    }

    @Test
    @DisplayName("a loss lowers the stock and writes a negative ADJUSTMENT_LOSS row with the new balance, actor and time")
    void loss() {
        StockAdjustmentResponse response = service.adjust(MANAGER, t1,
                new StockMovementRequests.Adjust("LOSS", l("12.5"), "  Evaporation loss found at morning dip  "), METADATA);

        assertEquals(l("4987.500"), stock());
        StockMovement row = ledger.all().get(1);
        assertEquals(StockMovementType.ADJUSTMENT_LOSS, row.type());
        assertEquals(l("-12.500"), row.quantityLitres());
        assertEquals(l("4987.500"), row.balanceAfterLitres());
        assertEquals("Evaporation loss found at morning dip", row.reason(), "stored trimmed");
        assertEquals(9L, row.createdBy());
        assertEquals(NOW, row.createdAt());

        assertEquals(row.id(), response.movement().id());
        assertEquals("ADJUSTMENT_LOSS", response.movement().type());
        assertEquals(l("-12.500"), response.movement().quantityLitres());
        assertEquals(l("4987.500"), response.tank().currentStockLitres());
        assertEquals("PETROL", response.tank().fuelCategoryCode());
    }

    @Test
    @DisplayName("a gain raises the stock with a positive ADJUSTMENT_GAIN row")
    void gain() {
        StockAdjustmentResponse response = service.adjust(MANAGER, t1, gain("40.25"), METADATA);

        assertEquals(l("5040.250"), stock());
        assertEquals("ADJUSTMENT_GAIN", response.movement().type());
        assertEquals(l("40.250"), response.movement().quantityLitres());
        assertEquals(l("5040.250"), response.movement().balanceAfterLitres());
    }

    @Test
    @DisplayName("every adjustment is audited with the balance before and after and the reason")
    void audited() {
        int before = audit.events().size();
        service.adjust(MANAGER, t1, loss("100"), METADATA);

        assertEquals(before + 1, audit.events().size());
        AuditEvent event = audit.events().get(before);
        assertEquals("STOCK_ADJUSTED", event.action());
        assertEquals("FuelTank", event.entityType());
        assertEquals(t1, event.entityId());
        assertEquals(9L, event.actorUserId());
        assertEquals("ADJUSTMENT_LOSS", event.changes().get("type"));
        assertEquals(l("-100.000"), event.changes().get("quantityLitres"));
        assertEquals(l("5000.000"), event.changes().get("balanceBeforeLitres"));
        assertEquals(l("4900.000"), event.changes().get("balanceAfterLitres"));
        assertEquals("Evaporation loss found at morning dip", event.changes().get("reason"));
        assertEquals(ledger.all().get(1).id(), event.changes().get("movementId"));
    }

    @Test
    @DisplayName("losing everything is allowed; losing more than the stock is INSUFFICIENT_STOCK and writes nothing")
    void insufficientStock() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.adjust(MANAGER, t1, loss("5000.001"), METADATA));
        assertEquals("INSUFFICIENT_STOCK", e.errorCode());
        assertTrue(e.getMessage().contains("5000.000 L"), e.getMessage());
        assertEquals(l("5000.000"), stock());
        assertEquals(1, ledger.all().size(), "only the opening row");

        service.adjust(MANAGER, t1, loss("5000"), METADATA);
        assertEquals(0, stock().signum());
    }

    @Test
    @DisplayName("filling to the brim is allowed; a gain beyond capacity is CAPACITY_EXCEEDED and writes nothing")
    void capacityExceeded() {
        int auditBefore = audit.events().size();
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.adjust(MANAGER, t1, gain("5000.001"), METADATA));
        assertEquals("CAPACITY_EXCEEDED", e.errorCode());
        assertTrue(e.getMessage().contains("5000.000 L of space left"), e.getMessage());
        assertEquals(1, ledger.all().size());
        assertEquals(auditBefore, audit.events().size());

        service.adjust(MANAGER, t1, gain("5000"), METADATA);
        assertEquals(l("10000.000"), stock());
    }

    @Test
    @DisplayName("an inactive tank can't be adjusted; a tank under maintenance can (that is when losses are found)")
    void status() {
        tankService.changeStatus(ADMIN, t1, TankStatus.MAINTENANCE, METADATA);
        service.adjust(MANAGER, t1, loss("1"), METADATA);

        tankService.changeStatus(ADMIN, t1, TankStatus.INACTIVE, METADATA);
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.adjust(MANAGER, t1, loss("1"), METADATA));
        assertEquals("TANK_INACTIVE", e.errorCode());
        assertEquals(l("4999.000"), stock());
    }

    @Test
    @DisplayName("an unknown or deleted tank is a 404")
    void unknownTank() {
        assertThrows(ResourceNotFoundException.class, () -> service.adjust(MANAGER, 999, loss("1"), METADATA));

        service.adjust(MANAGER, t1, loss("5000"), METADATA);
        tankService.delete(ADMIN, t1, METADATA);
        assertThrows(ResourceNotFoundException.class, () -> service.adjust(MANAGER, t1, gain("1"), METADATA));
    }

    @Test
    @DisplayName("the ledger's balances form an unbroken chain ending at the tank's stock")
    void balanceChain() {
        for (String step : List.of("+10", "-2.5", "-0.001", "+300.75", "-1000")) {
            boolean in = step.startsWith("+");
            service.adjust(MANAGER, t1, in ? gain(step.substring(1)) : loss(step.substring(1)), METADATA);
        }

        BigDecimal running = BigDecimal.ZERO;
        for (StockMovement row : ledger.all()) {
            running = running.add(row.quantityLitres());
            assertEquals(running, row.balanceAfterLitres(), "row " + row.id());
            assertTrue(row.type().allowsSignOf(row.quantityLitres()), "sign of row " + row.id());
        }
        assertEquals(running, stock());
        assertEquals(l("4308.249"), stock());
        assertFalse(ledger.all().isEmpty());
    }

    // ------------------------------------------------------------------ ledger listing

    /** A service whose clock runs in India: a calendar day there starts at 18:30 UTC the day before. */
    private DefaultStockMovementService inKolkata() {
        return new DefaultStockMovementService(tanks, ledger, categories, TransactionOperations.passThrough(), audit,
                Clock.fixed(NOW, ZoneId.of("Asia/Kolkata")));
    }

    private long appendAt(String instant, StockMovementType type, String litres) {
        BigDecimal stock = tanks.findById(t1).orElseThrow().currentStockLitres();
        return ledger.append(t1, type, l(litres), stock, "Dip difference", 9L, Instant.parse(instant));
    }

    private static List<Long> ids(Page<StockMovementResponse> page) {
        return page.content().stream().map(StockMovementResponse::id).toList();
    }

    @Test
    @DisplayName("from/to are whole days in the business time zone, both inclusive")
    void dateRangeInBusinessZone() {
        long lastOf29 = appendAt("2026-11-29T18:29:59.999Z", StockMovementType.ADJUSTMENT_LOSS, "-1");   // 29 Nov 23:59:59.999 IST
        long firstOf30 = appendAt("2026-11-29T18:30:00Z", StockMovementType.ADJUSTMENT_GAIN, "2");       // 30 Nov 00:00 IST
        long lastOf30 = appendAt("2026-11-30T18:29:59.999Z", StockMovementType.ADJUSTMENT_LOSS, "-3");   // 30 Nov 23:59:59.999 IST
        long firstOf1 = appendAt("2026-11-30T18:30:00Z", StockMovementType.ADJUSTMENT_LOSS, "-4");       // 1 Dec 00:00 IST
        LocalDate nov30 = LocalDate.of(2026, 11, 30);
        DefaultStockMovementService kolkata = inKolkata();

        long opening = 1L;   // 04:30 UTC = 10:00 IST on 30 Nov
        assertEquals(List.of(lastOf30, opening, firstOf30), ids(kolkata.movements(t1, nov30, nov30, null, NEWEST_FIRST)));
        assertEquals(List.of(firstOf1, lastOf30, opening, firstOf30), ids(kolkata.movements(t1, nov30, null, null, NEWEST_FIRST)));
        assertEquals(List.of(lastOf30, opening, firstOf30, lastOf29), ids(kolkata.movements(t1, null, nov30, null, NEWEST_FIRST)));
        assertEquals(List.of(lastOf30), ids(kolkata.movements(t1, nov30, nov30, StockMovementType.ADJUSTMENT_LOSS, NEWEST_FIRST)));
        assertEquals(5, kolkata.movements(t1, null, null, null, NEWEST_FIRST).totalElements());
        assertEquals(List.of(lastOf29), ids(kolkata.movements(t1, LocalDate.of(2026, 11, 29), LocalDate.of(2026, 11, 29),
                StockMovementType.ADJUSTMENT_LOSS, NEWEST_FIRST)));
        assertEquals(List.of(firstOf30, lastOf29), ids(service.movements(t1, LocalDate.of(2026, 11, 29),
                LocalDate.of(2026, 11, 29), null, NEWEST_FIRST)), "the same day in UTC is a different window");
    }

    @Test
    @DisplayName("newest first by default; oldest first on request; responses carry the signed quantity and balance")
    void ordering() {
        service.adjust(MANAGER, t1, loss("10"), METADATA);
        service.adjust(MANAGER, t1, gain("4"), METADATA);   // same instant: the id decides

        Page<StockMovementResponse> newest = service.movements(t1, null, null, null, NEWEST_FIRST);
        assertEquals(List.of(3L, 2L, 1L), ids(newest));
        assertEquals("ADJUSTMENT_GAIN", newest.content().get(0).type());
        assertEquals(l("4994.000"), newest.content().get(0).balanceAfterLitres());
        assertEquals(l("-10.000"), newest.content().get(1).quantityLitres());

        PageRequest oldestFirst = new PageRequest(0, 2, Sort.by(Sort.Order.asc("createdAt")));
        Page<StockMovementResponse> page = service.movements(t1, null, null, null, oldestFirst);
        assertEquals(List.of(1L, 2L), ids(page));
        assertEquals(3, page.totalElements());
    }

    @Test
    @DisplayName("from after to is a 400; an unknown tank is a 404")
    void listingErrors() {
        LocalDate day = LocalDate.of(2026, 11, 30);
        BadRequestException e = assertThrows(BadRequestException.class,
                () -> service.movements(t1, day.plusDays(1), day, null, NEWEST_FIRST));
        assertTrue(e.getMessage().contains("'from'"), e.getMessage());
        assertThrows(ResourceNotFoundException.class, () -> service.movements(999, null, null, null, NEWEST_FIRST));
        assertEquals(1, service.movements(t1, day, day, null, NEWEST_FIRST).totalElements(), "from == to is one day");
    }

    @Test
    @DisplayName("one movement by id, only through its own tank")
    void singleMovement() {
        long movementId = service.adjust(MANAGER, t1, loss("1.5"), METADATA).movement().id();
        long t2 = tankService.create(ADMIN, new FuelTankRequests.Create("T2", tanks.findById(t1).orElseThrow().fuelCategoryId(),
                l("5000"), l("500"), null), METADATA).id();

        StockMovementResponse movement = service.movement(t1, movementId);
        assertEquals(l("-1.500"), movement.quantityLitres());
        assertEquals("Evaporation loss found at morning dip", movement.reason());
        assertThrows(ResourceNotFoundException.class, () -> service.movement(t2, movementId), "not T2's movement");
        assertThrows(ResourceNotFoundException.class, () -> service.movement(t1, 999));
        assertThrows(ResourceNotFoundException.class, () -> service.movement(999, movementId));
    }

    // ------------------------------------------------------------------ low stock

    private long tank(String number, String capacity, String threshold, String opening) {
        return tankService.create(ADMIN, new FuelTankRequests.Create(number, tanks.findById(t1).orElseThrow().fuelCategoryId(),
                l(capacity), l(threshold), l(opening)), METADATA).id();
    }

    @Test
    @DisplayName("low stock: active tanks below their threshold, most urgent first, with the numbers to order fuel")
    void lowStock() {
        tank("T2", "10000", "2000", "1000");        // 50 % of threshold
        tank("T3", "20000", "5000", "250");         // 5 %
        tank("T4", "10000", "2000", "2000");        // exactly at the threshold: not low
        long maintenance = tank("T5", "10000", "2000", "0");
        tankService.changeStatus(ADMIN, maintenance, TankStatus.MAINTENANCE, METADATA);   // not dispensing: no alert
        long retired = tank("T6", "10000", "2000", "0");
        tankService.delete(ADMIN, retired, METADATA);
        service.adjust(MANAGER, t1, loss("4100"), METADATA);   // T1: 900 of 1000 L threshold = 90 %

        List<LowStockTankResponse> low = service.lowStock(20);

        assertEquals(List.of("T3", "T2", "T1"), low.stream().map(LowStockTankResponse::tankNumber).toList());
        LowStockTankResponse t3 = low.get(0);
        assertEquals(l("250.000"), t3.currentStockLitres());
        assertEquals(l("4750.000"), t3.shortfallLitres());
        assertEquals(l("19750.000"), t3.refillableLitres());
        assertEquals(new BigDecimal("5.0"), t3.percentOfThreshold());
        assertEquals(new BigDecimal("1.3"), t3.fillPercent());
        assertEquals("PETROL", t3.fuelCategoryCode());
        assertEquals(List.of("T3"), service.lowStock(1).stream().map(LowStockTankResponse::tankNumber).toList());
    }

    @Test
    @DisplayName("no low tanks, an empty list")
    void noLowStock() {
        assertTrue(service.lowStock(5).isEmpty());
    }

    @Test
    @DisplayName("ledger times are kept at PostgreSQL's microsecond precision, so a day's last instant stays in that day")
    void microsecondPrecision() {
        Clock nanos = Clock.fixed(Instant.parse("2026-11-30T18:29:59.999999700Z"), ZoneId.of("Asia/Kolkata"));
        DefaultStockMovementService precise = new DefaultStockMovementService(tanks, ledger, categories,
                TransactionOperations.passThrough(), audit, nanos);

        StockAdjustmentResponse response = precise.adjust(MANAGER, t1, loss("1"), METADATA);

        Instant expected = Instant.parse("2026-11-30T18:29:59.999999Z");
        assertEquals(expected, response.movement().createdAt());
        assertEquals(expected, ledger.all().get(1).createdAt());
        LocalDate nov30 = LocalDate.of(2026, 11, 30);
        assertEquals(List.of(2L), ids(precise.movements(t1, nov30, nov30, StockMovementType.ADJUSTMENT_LOSS, NEWEST_FIRST)));
    }
}
