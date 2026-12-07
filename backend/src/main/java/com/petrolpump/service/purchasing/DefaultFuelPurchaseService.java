package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.dto.purchasing.FuelPurchaseResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelPurchase;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.PurchaseOrderItem;
import com.petrolpump.entity.Supplier;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.mapper.FuelPurchaseMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.fuel.FuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.FuelPurchaseRepository;
import com.petrolpump.repository.purchasing.PurchaseOrderRepository;
import com.petrolpump.repository.purchasing.SupplierRepository;
import com.petrolpump.repository.tank.FuelTankRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.validation.FieldError;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Default {@link FuelPurchaseService}.
 *
 * <p><b>Lock order.</b> Deliveries acquire row locks in strict global order:
 * {@code suppliers -> purchase_orders (when linked) -> fuel_tanks -> fuel_purchases / fuel_stock_transactions},
 * preventing deadlocks against PO updates, supplier deletion, and concurrent tank receipts or adjustments.
 */
public final class DefaultFuelPurchaseService implements FuelPurchaseService {

    private final FuelPurchaseRepository purchases;
    private final SupplierRepository suppliers;
    private final PurchaseOrderRepository orders;
    private final FuelCategoryRepository categories;
    private final FuelTankRepository tanks;
    private final StockLedgerRepository ledger;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultFuelPurchaseService(FuelPurchaseRepository purchases, SupplierRepository suppliers,
                                      PurchaseOrderRepository orders, FuelCategoryRepository categories,
                                      FuelTankRepository tanks, StockLedgerRepository ledger,
                                      TransactionOperations transactions, AuditLogger auditLogger, Clock clock) {
        this.purchases = Objects.requireNonNull(purchases, "purchases");
        this.suppliers = Objects.requireNonNull(suppliers, "suppliers");
        this.orders = Objects.requireNonNull(orders, "orders");
        this.categories = Objects.requireNonNull(categories, "categories");
        this.tanks = Objects.requireNonNull(tanks, "tanks");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public FuelPurchaseResponse receive(AuthenticatedUser actor, FuelPurchaseRequests.Receive request,
                                        RequestMetadata metadata) {
        LocalDate invoiceDate = request.invoiceDate() != null ? request.invoiceDate() : LocalDate.now(clock);
        String invoiceNumber = FuelPurchase.normalizeInvoiceNumber(request.invoiceNumber());
        PaymentStatus initialPaymentStatus = request.paymentStatus() == null
                ? PaymentStatus.UNPAID
                : PaymentStatus.valueOf(request.paymentStatus());

        return transactions.inTransaction(() -> {
            Supplier supplier = lockActiveSupplier(request.supplierId());                           // lock 1: supplier
            PurchaseOrder order = request.purchaseOrderId() == null                               // lock 2: PO (optional)
                    ? null
                    : lockReceivableOrder(request.purchaseOrderId(), supplier);
            FuelTank tank = tanks.findByIdForUpdate(request.tankId())                             // lock 3: tank
                    .orElseThrow(() -> missingField("tankId"));

            long fuelCategoryId = request.fuelCategoryId() != null ? request.fuelCategoryId() : tank.fuelCategoryId();
            FuelCategory category = categories.findById(fuelCategoryId)
                    .orElseThrow(() -> missingField("fuelCategoryId"));
            if (fuelCategoryId != tank.fuelCategoryId()) {
                throw new BusinessRuleException("TANK_FUEL_MISMATCH",
                        "Tank " + tank.tankNumber() + " does not store fuel category " + category.code());
            }
            if (!category.isActive()) {
                throw new BusinessRuleException("FUEL_CATEGORY_INACTIVE",
                        "Fuel category " + category.code() + " is inactive and cannot receive stock");
            }
            if (tank.status() == TankStatus.INACTIVE) {
                throw new BusinessRuleException("TANK_INACTIVE",
                        "Tank " + tank.tankNumber() + " is INACTIVE and cannot receive stock");
            }
            if (order != null) {
                validateAgainstOrder(order, category, request.quantityLitres());
            }
            BigDecimal availableSpace = tank.capacityLitres().subtract(tank.currentStockLitres());
            if (request.quantityLitres().compareTo(availableSpace) > 0) {
                throw new BusinessRuleException("CAPACITY_EXCEEDED",
                        "Delivery of " + request.quantityLitres() + " L exceeds available tank space ("
                                + availableSpace + " L) in tank " + tank.tankNumber());
            }
            if (purchases.existsBySupplierAndInvoice(supplier.id(), invoiceNumber)) {
                throw duplicateInvoice(supplier.code(), invoiceNumber);
            }

            BigDecimal expectedTotal = previewTotalAmount(
                    request.quantityLitres(), request.unitPrice(), request.taxRate());
            validatePaymentAgainstTotal(initialPaymentStatus, request.paidAmount(), expectedTotal);

            Instant receivedAt = now();
            FuelPurchase purchase = new FuelPurchase(supplier.id(), order == null ? null : order.id(),
                    category.id(), tank.id(), invoiceNumber, invoiceDate, request.quantityLitres(),
                    request.unitPrice(), request.taxRate(), initialPaymentStatus, request.paidAmount(),
                    request.paymentReference(), request.notes(), receivedAt, actor.userId());
            FuelPurchase saved = saveWithUniqueCheck(supplier.code(), invoiceNumber, () -> purchases.save(purchase));

            tank.applyMovement(saved.quantityLitres());
            FuelTank savedTank = tanks.save(tank);
            String ledgerReason = "Purchase invoice " + saved.invoiceNumber()
                    + (order != null ? " (PO " + order.poNumber() + ")" : "");
            long movementId = ledger.append(savedTank.id(), StockMovementType.PURCHASE, saved.quantityLitres(),
                    savedTank.currentStockLitres(), ledgerReason, "FUEL_PURCHASE", saved.id(),
                    actor.userId(), receivedAt);

            PurchaseOrder updatedOrder = order == null ? null : advanceOrderProgress(order);

            Map<String, Object> auditDetails = new LinkedHashMap<>();
            auditDetails.put("invoiceNumber", saved.invoiceNumber());
            auditDetails.put("supplierCode", supplier.code());
            auditDetails.put("fuelCategoryCode", category.code());
            auditDetails.put("tankNumber", savedTank.tankNumber());
            auditDetails.put("quantityLitres", saved.quantityLitres());
            auditDetails.put("totalAmount", saved.totalAmount());
            auditDetails.put("paymentStatus", saved.paymentStatus().name());
            auditDetails.put("stockMovementId", movementId);
            auditDetails.put("tankStockAfterLitres", savedTank.currentStockLitres());
            if (updatedOrder != null) {
                auditDetails.put("poNumber", updatedOrder.poNumber());
                auditDetails.put("poStatus", updatedOrder.status().name());
            }
            auditLogger.record(new AuditEvent("FUEL_PURCHASE_RECEIVED", "FuelPurchase", saved.id(),
                    actor.userId(), auditDetails, metadata));

            return FuelPurchaseMapper.toResponse(saved, supplier, updatedOrder, category, savedTank,
                    movementId, savedTank.currentStockLitres());
        });
    }

    @Override
    public FuelPurchaseResponse updatePaymentStatus(AuthenticatedUser actor, long id,
                                                    FuelPurchaseRequests.UpdatePaymentStatus request,
                                                    RequestMetadata metadata) {
        PaymentStatus targetStatus = PaymentStatus.valueOf(request.paymentStatus());
        return transactions.inTransaction(() -> {
            FuelPurchase purchase = purchases.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            PaymentStatus beforeStatus = purchase.paymentStatus();
            BigDecimal beforePaid = purchase.paidAmount();
            if (!beforeStatus.canTransitionTo(targetStatus)) {
                throw new BusinessRuleException("INVALID_PAYMENT_TRANSITION",
                        "Purchase invoice " + purchase.invoiceNumber() + " cannot move payment status from "
                                + beforeStatus + " to " + targetStatus);
            }
            validatePaymentAgainstTotal(targetStatus, request.paidAmount(), purchase.totalAmount());

            Instant paidAt = now();
            purchase.updatePayment(targetStatus, request.paidAmount(), request.paymentReference(), paidAt, actor.userId());
            FuelPurchase saved = purchases.save(purchase);

            Map<String, Object> auditDetails = new LinkedHashMap<>();
            auditDetails.put("invoiceNumber", saved.invoiceNumber());
            auditDetails.put("beforeStatus", beforeStatus.name());
            auditDetails.put("afterStatus", saved.paymentStatus().name());
            auditDetails.put("beforePaidAmount", beforePaid);
            auditDetails.put("afterPaidAmount", saved.paidAmount());
            if (saved.paymentReference() != null) {
                auditDetails.put("paymentReference", saved.paymentReference());
            }
            auditLogger.record(new AuditEvent("FUEL_PURCHASE_PAYMENT_UPDATED", "FuelPurchase", saved.id(),
                    actor.userId(), auditDetails, metadata));

            return toResponse(saved);
        });
    }

    @Override
    public FuelPurchaseResponse get(long id) {
        return toResponse(purchases.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Override
    public Page<FuelPurchaseResponse> search(Long supplierId, Long purchaseOrderId, Long fuelCategoryId, Long tankId,
                                             PaymentStatus paymentStatus, LocalDate from, LocalDate to, String term,
                                             PageRequest request) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("Query parameter 'from' (" + from + ") must not be after 'to' (" + to + ")");
        }
        Page<FuelPurchase> page = purchases.search(supplierId, purchaseOrderId, fuelCategoryId, tankId,
                paymentStatus, from, to, term, request);
        if (page.content().isEmpty()) {
            return page.map(ignored -> null);
        }
        Map<Long, Supplier> supplierMap = suppliers.findByIdsIncludingDeleted(
                page.content().stream().map(FuelPurchase::supplierId).toList());
        Map<Long, FuelCategory> categoryMap = categoriesById();
        Map<Long, FuelTank> tankMap = tanksById();
        Map<Long, PurchaseOrder> orderMap = ordersById(page.content());
        return page.map(purchase -> FuelPurchaseMapper.toResponse(
                purchase,
                supplierMap.get(purchase.supplierId()),
                purchase.purchaseOrderId() == null ? null : orderMap.get(purchase.purchaseOrderId()),
                categoryMap.get(purchase.fuelCategoryId()),
                tankMap.get(purchase.tankId()),
                null,
                null));
    }

    private Supplier lockActiveSupplier(long supplierId) {
        Supplier supplier = suppliers.findByIdForUpdate(supplierId).orElseThrow(() -> missingField("supplierId"));
        if (!supplier.status().acceptsPurchaseOrders()) {
            throw new BusinessRuleException("SUPPLIER_INACTIVE",
                    "Supplier " + supplier.code() + " is inactive; reactivate it before receiving purchases");
        }
        return supplier;
    }

    private PurchaseOrder lockReceivableOrder(long purchaseOrderId, Supplier supplier) {
        PurchaseOrder order = orders.findByIdForUpdate(purchaseOrderId).orElseThrow(() -> missingField("purchaseOrderId"));
        if (order.supplierId() != supplier.id()) {
            throw new BusinessRuleException("PO_SUPPLIER_MISMATCH",
                    "Purchase order " + order.poNumber() + " belongs to a different supplier than " + supplier.code());
        }
        if (!order.status().acceptsDelivery()) {
            throw new BusinessRuleException("ORDER_NOT_RECEIVABLE",
                    "Purchase order " + order.poNumber() + " is " + order.status() + " and cannot accept deliveries");
        }
        return order;
    }

    private void validateAgainstOrder(PurchaseOrder order, FuelCategory category, BigDecimal quantityLitres) {
        PurchaseOrderItem matchedLine = order.items().stream()
                .filter(item -> item.fuelCategoryId() == category.id())
                .findFirst()
                .orElseThrow(() -> new BusinessRuleException("PO_FUEL_MISMATCH",
                        "Purchase order " + order.poNumber() + " does not contain fuel category " + category.code()));
        Map<Long, BigDecimal> receivedByFuel = purchases.sumReceivedByFuelForOrder(order.id());
        BigDecimal alreadyReceived = receivedByFuel.getOrDefault(category.id(), BigDecimal.ZERO);
        BigDecimal remaining = matchedLine.quantityLitres().subtract(alreadyReceived);
        if (quantityLitres.compareTo(remaining) > 0) {
            throw new BusinessRuleException("PO_QUANTITY_EXCEEDED",
                    "Delivery of " + quantityLitres + " L exceeds remaining PO quantity (" + remaining
                            + " L) for " + category.code() + " on " + order.poNumber());
        }
    }

    private PurchaseOrder advanceOrderProgress(PurchaseOrder order) {
        Map<Long, BigDecimal> receivedByFuel = purchases.sumReceivedByFuelForOrder(order.id());
        boolean allFullyReceived = order.items().stream().allMatch(item ->
                receivedByFuel.getOrDefault(item.fuelCategoryId(), BigDecimal.ZERO)
                        .compareTo(item.quantityLitres()) >= 0);
        order.markReceived(allFullyReceived);
        return orders.save(order);
    }

    private static BigDecimal previewTotalAmount(BigDecimal quantityLitres, BigDecimal unitPrice, BigDecimal taxRate) {
        BigDecimal rate = taxRate == null ? BigDecimal.ZERO : taxRate;
        BigDecimal taxable = quantityLitres.multiply(unitPrice).setScale(FuelPurchase.MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal tax = taxable.multiply(rate).divide(new BigDecimal("100"), FuelPurchase.MONEY_SCALE, RoundingMode.HALF_UP);
        return taxable.add(tax);
    }

    private static void validatePaymentAgainstTotal(PaymentStatus status, BigDecimal paidAmount, BigDecimal totalAmount) {
        switch (status) {
            case UNPAID -> {
                if (paidAmount != null && paidAmount.signum() != 0) {
                    throw new BusinessRuleException("INVALID_PAYMENT_AMOUNT",
                            "UNPAID purchase must have paidAmount of 0");
                }
            }
            case PARTIALLY_PAID -> {
                if (paidAmount == null || paidAmount.signum() <= 0 || paidAmount.compareTo(totalAmount) >= 0) {
                    throw new BusinessRuleException("INVALID_PAYMENT_AMOUNT",
                            "PARTIALLY_PAID paidAmount must be greater than 0 and strictly less than invoice total ("
                                    + totalAmount + ")");
                }
            }
            case PAID -> {
                if (paidAmount != null && paidAmount.compareTo(totalAmount) != 0) {
                    throw new BusinessRuleException("INVALID_PAYMENT_AMOUNT",
                            "PAID paidAmount (" + paidAmount + ") must match invoice total (" + totalAmount + ")");
                }
            }
        }
    }

    private FuelPurchaseResponse toResponse(FuelPurchase purchase) {
        Map<Long, Supplier> supplierMap = suppliers.findByIdsIncludingDeleted(List.of(purchase.supplierId()));
        PurchaseOrder order = purchase.purchaseOrderId() == null ? null : orders.findById(purchase.purchaseOrderId()).orElse(null);
        FuelCategory category = categories.findById(purchase.fuelCategoryId()).orElse(null);
        FuelTank tank = tanks.findById(purchase.tankId()).orElse(null);
        return FuelPurchaseMapper.toResponse(purchase, supplierMap.get(purchase.supplierId()), order, category, tank,
                null, null);
    }

    private Map<Long, FuelCategory> categoriesById() {
        return categories.findAll().stream().collect(Collectors.toMap(FuelCategory::id, Function.identity()));
    }

    private Map<Long, FuelTank> tanksById() {
        return tanks.findAll().stream().collect(Collectors.toMap(FuelTank::id, Function.identity()));
    }

    private Map<Long, PurchaseOrder> ordersById(List<FuelPurchase> items) {
        Map<Long, PurchaseOrder> map = new HashMap<>();
        items.stream()
                .map(FuelPurchase::purchaseOrderId)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(poId -> orders.findById(poId).ifPresent(order -> map.put(poId, order)));
        return map;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static FuelPurchase saveWithUniqueCheck(String supplierCode, String invoiceNumber,
                                                    java.util.function.Supplier<FuelPurchase> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE
                    && "fuel_purchases_supplier_invoice_key".equals(e.constraint())) {
                throw duplicateInvoice(supplierCode, invoiceNumber);
            }
            throw e;
        }
    }

    private static DuplicateResourceException duplicateInvoice(String supplierCode, String invoiceNumber) {
        return new DuplicateResourceException("FuelPurchase", "invoiceNumber", invoiceNumber + " (" + supplierCode + ")");
    }

    private static ValidationException missingField(String field) {
        return new ValidationException(List.of(new FieldError(field, "does not exist", null)));
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("FuelPurchase", id);
    }
}
