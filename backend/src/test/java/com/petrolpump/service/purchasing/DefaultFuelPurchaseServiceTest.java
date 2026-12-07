package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.dto.purchasing.FuelPurchaseResponse;
import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.FuelPurchaseRepository;
import com.petrolpump.repository.purchasing.InMemoryFuelPurchaseRepository;
import com.petrolpump.repository.purchasing.InMemoryPurchaseOrderRepository;
import com.petrolpump.repository.purchasing.InMemorySupplierRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.tank.DefaultFuelTankService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DefaultFuelPurchaseServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Instant NOW = Instant.parse("2026-12-07T08:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(1, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "127.0.0.1", "test");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, FuelPurchaseRepository.SORT_FIELDS.defaultSort());

    private InMemoryFuelTankRepository tanks;
    private InMemoryStockLedgerRepository ledger;
    private RecordingAuditLogger audit;
    private DefaultSupplierService supplierService;
    private DefaultPurchaseOrderService orderService;
    private DefaultFuelPurchaseService service;

    private long ioclId;
    private long bpclId;
    private long petrolId;
    private long dieselId;
    private long inactiveFuelId;
    private long petrolTankId;
    private long dieselTankId;
    private long inactiveTankId;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, IST);
        InMemoryPurchaseOrderRepository orders = new InMemoryPurchaseOrderRepository(clock);
        InMemorySupplierRepository suppliers = new InMemorySupplierRepository(clock)
                .inUseWhen(orders::hasOpenOrderForSupplier);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        tanks = new InMemoryFuelTankRepository(clock);
        ledger = new InMemoryStockLedgerRepository();
        InMemoryFuelPurchaseRepository purchases = new InMemoryFuelPurchaseRepository(clock);
        audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();

        supplierService = new DefaultSupplierService(suppliers, tx, audit);
        DefaultFuelTankService tankService = new DefaultFuelTankService(tanks, ledger, categories, tx, audit, clock);
        orderService = new DefaultPurchaseOrderService(orders, suppliers, categories, tx, audit, clock);
        service = new DefaultFuelPurchaseService(
                purchases, suppliers, orders, categories, tanks, ledger, tx, audit, clock);

        ioclId = supplierService.create(MANAGER, new SupplierRequests.Create(
                "IOCL", "Indian Oil", null, null, null, null, null), METADATA).id();
        bpclId = supplierService.create(MANAGER, new SupplierRequests.Create(
                "BPCL", "Bharat Petroleum", null, null, null, null, null), METADATA).id();

        petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        dieselId = categories.save(new FuelCategory("DIESEL", "Diesel", null, new BigDecimal("92.35"))).id();
        FuelCategory oldFuel = new FuelCategory("KEROSENE", "Kerosene", null, new BigDecimal("70.00"));
        oldFuel.deactivate();
        inactiveFuelId = categories.save(oldFuel).id();

        petrolTankId = tankService.create(ADMIN, new FuelTankRequests.Create(
                "T1", petrolId, new BigDecimal("20000"), new BigDecimal("2000"), new BigDecimal("5000")), METADATA).id();
        dieselTankId = tankService.create(ADMIN, new FuelTankRequests.Create(
                "T2", dieselId, new BigDecimal("25000"), new BigDecimal("2000"), new BigDecimal("4000")), METADATA).id();

        FuelTank disabledTank = new FuelTank("T_OLD", petrolId, new BigDecimal("10000"), new BigDecimal("1000"));
        disabledTank.changeStatus(TankStatus.INACTIVE);
        inactiveTankId = tanks.save(disabledTank).id();
    }

    private AuditEvent lastEvent() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("direct delivery derives fuel from tank, increments tank stock, appends PURCHASE ledger entry and audits")
    void directDelivery() {
        FuelPurchaseResponse response = service.receive(MANAGER, new FuelPurchaseRequests.Receive(
                ioclId, null, null, petrolTankId, " iocl-001 ", null,
                new BigDecimal("4000"), new BigDecimal("95.00"), new BigDecimal("18.00"),
                null, null, null, "Direct spot purchase"), METADATA);

        assertEquals("IOCL-001", response.invoiceNumber());
        assertEquals(TODAY, response.invoiceDate());
        assertEquals(petrolId, response.fuelCategoryId());
        assertEquals("PETROL", response.fuelCategoryCode());
        assertEquals("T1", response.tankNumber());
        assertEquals(new BigDecimal("380000.00"), response.taxableAmount());
        assertEquals(new BigDecimal("68400.00"), response.taxAmount());
        assertEquals(new BigDecimal("448400.00"), response.totalAmount());
        assertEquals("UNPAID", response.paymentStatus());
        assertEquals(new BigDecimal("9000.000"), response.tankStockAfterLitres());
        assertNotNull(response.stockMovementId());

        assertEquals(new BigDecimal("9000.000"), tanks.findById(petrolTankId).orElseThrow().currentStockLitres());

        StockMovement movement = ledger.findById(petrolTankId, response.stockMovementId()).orElseThrow();
        assertEquals(StockMovementType.PURCHASE, movement.type());
        assertEquals(new BigDecimal("4000.000"), movement.quantityLitres());
        assertEquals(new BigDecimal("9000.000"), movement.balanceAfterLitres());
        assertEquals("FUEL_PURCHASE", movement.referenceType());
        assertEquals(response.id(), movement.referenceId());

        assertEquals("FUEL_PURCHASE_RECEIVED", lastEvent().action());
    }

    @Test
    @DisplayName("PO deliveries advance PO across PARTIALLY_RECEIVED -> RECEIVED and guard remaining quantities")
    void poDeliveryLifecycle() {
        PurchaseOrderResponse po = orderService.create(MANAGER, new PurchaseOrderRequests.Create(
                null, ioclId, TODAY, TODAY.plusDays(1), null, true,
                List.of(
                        new PurchaseOrderRequests.Item(petrolId, new BigDecimal("6000"), new BigDecimal("95.00"), new BigDecimal("18.00")),
                        new PurchaseOrderRequests.Item(dieselId, new BigDecimal("4000"), new BigDecimal("85.00"), BigDecimal.ZERO))),
                METADATA);

        FuelPurchaseResponse first = service.receive(MANAGER, new FuelPurchaseRequests.Receive(
                ioclId, po.id(), petrolId, petrolTankId, "INV-PO-1", TODAY,
                new BigDecimal("2500"), new BigDecimal("95.00"), new BigDecimal("18.00"),
                null, null, null, null), METADATA);
        assertEquals(po.poNumber(), first.poNumber());
        assertEquals("PARTIALLY_RECEIVED", orderService.get(po.id()).status());

        // Over-delivery against petrol's remaining 3500 L fails before touching stock
        assertEquals("PO_QUANTITY_EXCEEDED", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, po.id(), petrolId, petrolTankId, "INV-OVER", TODAY,
                        new BigDecimal("3500.001"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA)).errorCode());

        // Complete petrol (3500) -> still PARTIALLY_RECEIVED because diesel is pending
        service.receive(MANAGER, new FuelPurchaseRequests.Receive(
                ioclId, po.id(), petrolId, petrolTankId, "INV-PO-2", TODAY,
                new BigDecimal("3500"), new BigDecimal("95.00"), new BigDecimal("18.00"),
                null, null, null, null), METADATA);
        assertEquals("PARTIALLY_RECEIVED", orderService.get(po.id()).status());

        // Receive full diesel (4000) -> PO transitions to RECEIVED
        service.receive(MANAGER, new FuelPurchaseRequests.Receive(
                ioclId, po.id(), dieselId, dieselTankId, "INV-PO-3", TODAY,
                new BigDecimal("4000"), new BigDecimal("85.00"), BigDecimal.ZERO,
                null, null, null, null), METADATA);
        assertEquals("RECEIVED", orderService.get(po.id()).status());

        // Further deliveries against a RECEIVED PO are rejected
        assertEquals("ORDER_NOT_RECEIVABLE", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, po.id(), petrolId, petrolTankId, "INV-EXTRA", TODAY,
                        new BigDecimal("100"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA)).errorCode());
    }

    @Test
    @DisplayName("enforces business rules for tank, supplier, fuel category, PO matching, and duplicate invoices")
    void businessRulesAndValidation() {
        PurchaseOrderResponse draftPo = orderService.create(MANAGER, new PurchaseOrderRequests.Create(
                null, ioclId, TODAY, null, null, false,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("5000"), new BigDecimal("95.00"), null))),
                METADATA);
        assertEquals("ORDER_NOT_RECEIVABLE", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, draftPo.id(), petrolId, petrolTankId, "INV-DRAFT", TODAY,
                        new BigDecimal("1000"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA)).errorCode());

        PurchaseOrderResponse submittedPo = orderService.changeStatus(MANAGER, draftPo.id(),
                new PurchaseOrderRequests.ChangeStatus(PurchaseOrderStatus.SUBMITTED.name(), null), METADATA);
        assertEquals("PO_SUPPLIER_MISMATCH", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(bpclId, submittedPo.id(), petrolId, petrolTankId, "INV-SUP", TODAY,
                        new BigDecimal("1000"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA)).errorCode());

        assertEquals("TANK_FUEL_MISMATCH", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, null, dieselId, petrolTankId, "INV-FUEL", TODAY,
                        new BigDecimal("1000"), new BigDecimal("85.00"), null, null, null, null, null),
                METADATA)).errorCode());

        FuelTank keroseneTank = tanks.save(new FuelTank("T_KER", inactiveFuelId, new BigDecimal("5000"), BigDecimal.ZERO));
        assertEquals("FUEL_CATEGORY_INACTIVE", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, null, null, keroseneTank.id(), "INV-INACT-F", TODAY,
                        new BigDecimal("1000"), new BigDecimal("70.00"), null, null, null, null, null),
                METADATA)).errorCode());

        assertEquals("TANK_INACTIVE", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, null, null, inactiveTankId, "INV-INACT-T", TODAY,
                        new BigDecimal("1000"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA)).errorCode());

        assertEquals("CAPACITY_EXCEEDED", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, null, null, petrolTankId, "INV-CAP", TODAY,
                        new BigDecimal("15001"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA)).errorCode());

        supplierService.changeStatus(ADMIN, bpclId, SupplierStatus.INACTIVE, METADATA);
        assertEquals("SUPPLIER_INACTIVE", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(bpclId, null, null, petrolTankId, "INV-SUP-INACT", TODAY,
                        new BigDecimal("1000"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA)).errorCode());

        assertThrows(ValidationException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(999L, null, null, petrolTankId, "INV-422", TODAY,
                        new BigDecimal("1000"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA));
        assertThrows(ValidationException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, null, null, 999L, "INV-422", TODAY,
                        new BigDecimal("1000"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA));

        assertEquals("INVALID_PAYMENT_AMOUNT", assertThrows(BusinessRuleException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, null, null, petrolTankId, "INV-BADPAY", TODAY,
                        new BigDecimal("1000"), new BigDecimal("95.00"), null,
                        "PAID", new BigDecimal("100.00"), null, null),
                METADATA)).errorCode());

        service.receive(MANAGER, new FuelPurchaseRequests.Receive(
                ioclId, null, null, petrolTankId, "INV-DUP", TODAY,
                new BigDecimal("1000"), new BigDecimal("95.00"), null, null, null, null, null), METADATA);
        assertThrows(DuplicateResourceException.class, () -> service.receive(MANAGER,
                new FuelPurchaseRequests.Receive(ioclId, null, null, petrolTankId, "inv-dup", TODAY,
                        new BigDecimal("500"), new BigDecimal("95.00"), null, null, null, null, null),
                METADATA));
    }

    @Test
    @DisplayName("updates payment status, protects settled invoices, and filters purchases cleanly")
    void paymentLifecycleAndSearch() {
        FuelPurchaseResponse received = service.receive(MANAGER, new FuelPurchaseRequests.Receive(
                ioclId, null, null, petrolTankId, "INV-PAY-1", TODAY,
                new BigDecimal("1000"), new BigDecimal("100.00"), null, null, null, null, null), METADATA);

        assertEquals("INVALID_PAYMENT_AMOUNT", assertThrows(BusinessRuleException.class, () ->
                service.updatePaymentStatus(ADMIN, received.id(),
                        new FuelPurchaseRequests.UpdatePaymentStatus("PARTIALLY_PAID", new BigDecimal("100000.00"), null),
                        METADATA)).errorCode());

        FuelPurchaseResponse partial = service.updatePaymentStatus(ADMIN, received.id(),
                new FuelPurchaseRequests.UpdatePaymentStatus("PARTIALLY_PAID", new BigDecimal("40000.00"), "NEFT-1"),
                METADATA);
        assertEquals("PARTIALLY_PAID", partial.paymentStatus());
        assertEquals(new BigDecimal("40000.00"), partial.paidAmount());
        assertEquals(NOW, partial.paidAt());
        assertEquals("FUEL_PURCHASE_PAYMENT_UPDATED", lastEvent().action());

        FuelPurchaseResponse paid = service.updatePaymentStatus(ADMIN, received.id(),
                new FuelPurchaseRequests.UpdatePaymentStatus("PAID", null, "NEFT-2"), METADATA);
        assertEquals("PAID", paid.paymentStatus());
        assertEquals(new BigDecimal("100000.00"), paid.paidAmount());
        assertEquals("NEFT-2", paid.paymentReference());

        assertEquals("INVALID_PAYMENT_TRANSITION", assertThrows(BusinessRuleException.class, () ->
                service.updatePaymentStatus(ADMIN, received.id(),
                        new FuelPurchaseRequests.UpdatePaymentStatus("PARTIALLY_PAID", new BigDecimal("50000.00"), null),
                        METADATA)).errorCode());

        assertThrows(ResourceNotFoundException.class, () -> service.get(999L));
        assertThrows(BadRequestException.class, () -> service.search(
                null, null, null, null, null, TODAY, TODAY.minusDays(1), null, DEFAULT));

        assertEquals(List.of(received.id()),
                service.search(ioclId, null, petrolId, petrolTankId, PaymentStatus.PAID, TODAY, TODAY, "pay-1", DEFAULT)
                        .content().stream().map(FuelPurchaseResponse::id).toList());
        assertNull(paid.stockMovementId());
    }
}
