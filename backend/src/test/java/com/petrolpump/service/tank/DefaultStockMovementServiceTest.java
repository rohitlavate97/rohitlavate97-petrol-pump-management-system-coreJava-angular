package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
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

class DefaultStockMovementServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T04:30:00Z");
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(9, "asha.k", Set.of(RoleCode.MANAGER));
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");

    private InMemoryFuelTankRepository tanks;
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
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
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
}
