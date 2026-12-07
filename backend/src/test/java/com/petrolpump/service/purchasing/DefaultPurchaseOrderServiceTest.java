package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.InMemoryPurchaseOrderRepository;
import com.petrolpump.repository.purchasing.InMemorySupplierRepository;
import com.petrolpump.repository.purchasing.PurchaseOrderRepository;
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
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DefaultPurchaseOrderServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "127.0.0.1", "test");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, PurchaseOrderRepository.SORT_FIELDS.defaultSort());

    private RecordingAuditLogger audit;
    private DefaultSupplierService supplierService;
    private DefaultPurchaseOrderService service;
    private long ioclId;
    private long petrolId;
    private long dieselId;
    private long inactiveFuelId;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, IST);
        InMemoryPurchaseOrderRepository orders = new InMemoryPurchaseOrderRepository(clock);
        InMemorySupplierRepository suppliers = new InMemorySupplierRepository(clock)
                .inUseWhen(orders::hasOpenOrderForSupplier);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();

        supplierService = new DefaultSupplierService(suppliers, tx, audit);
        service = new DefaultPurchaseOrderService(orders, suppliers, categories, tx, audit, clock);

        ioclId = supplierService.create(MANAGER, new SupplierRequests.Create(
                "IOCL", "Indian Oil", null, null, null, null, null), METADATA).id();
        petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        dieselId = categories.save(new FuelCategory("DIESEL", "Diesel", null, new BigDecimal("92.35"))).id();
        FuelCategory oldFuel = new FuelCategory("ETHANOL", "Ethanol", null, new BigDecimal("70.00"));
        oldFuel.deactivate();
        inactiveFuelId = categories.save(oldFuel).id();
    }

    private AuditEvent lastEvent() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("create auto-generates PO number, resolves supplier and fuel names, and computes tax/totals")
    void createAndUpdateDraft() {
        PurchaseOrderResponse created = service.create(MANAGER, new PurchaseOrderRequests.Create(
                null, ioclId, null, TODAY.plusDays(2), "Morning delivery", false,
                List.of(
                        new PurchaseOrderRequests.Item(petrolId, new BigDecimal("5000"), new BigDecimal("95.00"), new BigDecimal("18")),
                        new PurchaseOrderRequests.Item(dieselId, new BigDecimal("10000"), new BigDecimal("85.00"), null))),
                METADATA);

        assertEquals("PO-2026-0001", created.poNumber());
        assertEquals("IOCL", created.supplierCode());
        assertEquals("DRAFT", created.status());
        assertEquals(new BigDecimal("1325000.00"), created.taxableAmount());
        assertEquals(new BigDecimal("85500.00"), created.taxAmount());
        assertEquals(new BigDecimal("1410500.00"), created.totalAmount());
        assertEquals("PETROL", created.items().get(0).fuelCategoryCode());
        assertEquals("PURCHASE_ORDER_CREATED", lastEvent().action());

        PurchaseOrderResponse updated = service.update(MANAGER, created.id(), new PurchaseOrderRequests.Update(
                ioclId, TODAY, TODAY.plusDays(3), "Revised qty",
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("6000"), new BigDecimal("95.00"), BigDecimal.ZERO))),
                METADATA);

        assertEquals(new BigDecimal("570000.00"), updated.totalAmount());
        assertEquals(1, updated.items().size());
        assertEquals("PURCHASE_ORDER_UPDATED", lastEvent().action());
    }

    @Test
    @DisplayName("validates unknown/inactive supplier or fuel, duplicate fuel lines, and duplicate PO number")
    void guards() {
        assertThrows(ValidationException.class, () -> service.create(MANAGER, new PurchaseOrderRequests.Create(
                null, 99L, TODAY, null, null, null,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("90"), null))), METADATA));

        assertThrows(ValidationException.class, () -> service.create(MANAGER, new PurchaseOrderRequests.Create(
                null, ioclId, TODAY, TODAY.minusDays(1), null, null,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("90"), null))), METADATA));

        assertThrows(ValidationException.class, () -> service.create(MANAGER, new PurchaseOrderRequests.Create(
                null, ioclId, TODAY, null, null, null,
                List.of(
                        new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("90"), null),
                        new PurchaseOrderRequests.Item(petrolId, new BigDecimal("2000"), new BigDecimal("90"), null))), METADATA));

        assertEquals("FUEL_CATEGORY_INACTIVE", assertThrows(BusinessRuleException.class, () -> service.create(MANAGER,
                new PurchaseOrderRequests.Create(null, ioclId, TODAY, null, null, null,
                        List.of(new PurchaseOrderRequests.Item(inactiveFuelId, new BigDecimal("1000"), new BigDecimal("60"), null))),
                METADATA)).errorCode());

        supplierService.changeStatus(MANAGER, ioclId, SupplierStatus.INACTIVE, METADATA);
        assertEquals("SUPPLIER_INACTIVE", assertThrows(BusinessRuleException.class, () -> service.create(MANAGER,
                new PurchaseOrderRequests.Create(null, ioclId, TODAY, null, null, null,
                        List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("90"), null))),
                METADATA)).errorCode());
        supplierService.changeStatus(MANAGER, ioclId, SupplierStatus.ACTIVE, METADATA);

        service.create(MANAGER, new PurchaseOrderRequests.Create("PO-CUSTOM-1", ioclId, TODAY, null, null, null,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("90"), null))), METADATA);
        assertThrows(DuplicateResourceException.class, () -> service.create(MANAGER, new PurchaseOrderRequests.Create(
                "po-custom-1", ioclId, TODAY, null, null, null,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("90"), null))), METADATA));
    }

    @Test
    @DisplayName("lifecycle transitions block edits after submission and release supplier lock when cancelled")
    void lifecycleAndSupplierDeleteGuard() {
        PurchaseOrderResponse po = service.create(MANAGER, new PurchaseOrderRequests.Create(
                null, ioclId, TODAY, null, null, true,
                List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("3000"), new BigDecimal("95"), null))), METADATA);

        assertEquals("SUBMITTED", po.status());
        assertNotNull(po.submittedAt());
        assertEquals("ORDER_NOT_EDITABLE", assertThrows(BusinessRuleException.class, () -> service.update(MANAGER, po.id(),
                new PurchaseOrderRequests.Update(ioclId, TODAY, null, null,
                        List.of(new PurchaseOrderRequests.Item(petrolId, new BigDecimal("1000"), new BigDecimal("95"), null))),
                METADATA)).errorCode());

        assertEquals("RESOURCE_IN_USE", assertThrows(BusinessRuleException.class,
                () -> supplierService.delete(MANAGER, ioclId, METADATA)).errorCode());

        PurchaseOrderResponse cancelled = service.changeStatus(MANAGER, po.id(),
                new PurchaseOrderRequests.ChangeStatus("CANCELLED", "No tanker slot"), METADATA);
        assertEquals("CANCELLED", cancelled.status());
        assertEquals("PURCHASE_ORDER_CANCELLED", lastEvent().action());

        assertEquals("INVALID_STATUS_TRANSITION", assertThrows(BusinessRuleException.class,
                () -> service.changeStatus(MANAGER, po.id(), new PurchaseOrderRequests.ChangeStatus("SUBMITTED", null), METADATA))
                .errorCode());

        // Supplier can now be soft-deleted, and the cancelled order keeps its supplier code/name
        supplierService.delete(MANAGER, ioclId, METADATA);
        assertEquals("IOCL", service.get(po.id()).supplierCode());
        assertEquals(1, service.search(ioclId, PurchaseOrderStatus.CANCELLED, TODAY, TODAY, "PO-2026", DEFAULT).content().size());
        assertThrows(BadRequestException.class, () -> service.search(null, null, TODAY, TODAY.minusDays(1), null, DEFAULT));
        assertThrows(ResourceNotFoundException.class, () -> service.get(99));
    }
}
