package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.PurchaseOrderItem;
import com.petrolpump.entity.Supplier;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.mapper.PurchaseOrderMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.fuel.FuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.PurchaseOrderRepository;
import com.petrolpump.repository.purchasing.SupplierRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.validation.FieldError;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Default {@link PurchaseOrderService}.
 *
 * <p><b>Lock order.</b> Writes lock {@code suppliers} before {@code purchase_orders}, so creating
 * a purchase order and deleting a supplier serialize cleanly without deadlocks.
 */
public final class DefaultPurchaseOrderService implements PurchaseOrderService {

    private final PurchaseOrderRepository orders;
    private final SupplierRepository suppliers;
    private final FuelCategoryRepository categories;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultPurchaseOrderService(PurchaseOrderRepository orders, SupplierRepository suppliers,
                                       FuelCategoryRepository categories, TransactionOperations transactions,
                                       AuditLogger auditLogger, Clock clock) {
        this.orders = Objects.requireNonNull(orders, "orders");
        this.suppliers = Objects.requireNonNull(suppliers, "suppliers");
        this.categories = Objects.requireNonNull(categories, "categories");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public PurchaseOrderResponse create(AuthenticatedUser actor, PurchaseOrderRequests.Create request, RequestMetadata metadata) {
        LocalDate orderDate = request.orderDate() != null ? request.orderDate() : LocalDate.now(clock);
        validateDeliveryDate(orderDate, request.expectedDeliveryDate());
        return transactions.inTransaction(() -> {
            Supplier supplier = lockActiveSupplier(request.supplierId());                           // lock 1: supplier
            Map<Long, FuelCategory> categoryMap = categoriesById();
            List<PurchaseOrderItem> items = buildItems(request.items(), categoryMap);
            String poNumber = request.poNumber() != null
                    ? PurchaseOrder.normalizePoNumber(request.poNumber())
                    : orders.nextPoNumber(orderDate);
            if (orders.existsByPoNumber(poNumber, null)) {
                throw duplicatePoNumber(poNumber);
            }
            PurchaseOrder order = new PurchaseOrder(poNumber, supplier.id(), orderDate, request.expectedDeliveryDate(),
                    request.notes(), actor.userId(), items);
            if (Boolean.TRUE.equals(request.submit())) {
                order.submit(now());
            }
            PurchaseOrder saved = saveWithUniqueCheck(poNumber, () -> orders.save(order));
            auditLogger.record(new AuditEvent("PURCHASE_ORDER_CREATED", "PurchaseOrder", saved.id(), actor.userId(),
                    Map.of("poNumber", saved.poNumber(), "supplierCode", supplier.code(),
                            "status", saved.status().name(), "totalAmount", saved.totalAmount(),
                            "itemCount", saved.items().size()), metadata));
            return PurchaseOrderMapper.toResponse(saved, supplier, categoryMap);
        });
    }

    @Override
    public PurchaseOrderResponse update(AuthenticatedUser actor, long id, PurchaseOrderRequests.Update request,
                                        RequestMetadata metadata) {
        LocalDate orderDate = request.orderDate() != null ? request.orderDate() : LocalDate.now(clock);
        validateDeliveryDate(orderDate, request.expectedDeliveryDate());
        return transactions.inTransaction(() -> {
            Supplier supplier = lockActiveSupplier(request.supplierId());                           // lock 1: supplier
            PurchaseOrder order = orders.findByIdForUpdate(id).orElseThrow(() -> notFound(id));     // lock 2: purchase_order
            if (!order.status().isEditable()) {
                throw new BusinessRuleException("ORDER_NOT_EDITABLE", "Purchase order " + order.poNumber()
                        + " is " + order.status() + " and can no longer be edited");
            }
            Map<Long, FuelCategory> categoryMap = categoriesById();
            List<PurchaseOrderItem> items = buildItems(request.items(), categoryMap);
            Map<String, Object> before = Map.of("supplierId", order.supplierId(), "totalAmount", order.totalAmount(),
                    "itemCount", order.items().size());
            order.updateDraft(supplier.id(), orderDate, request.expectedDeliveryDate(), request.notes(), items);
            PurchaseOrder saved = orders.save(order);
            auditLogger.record(new AuditEvent("PURCHASE_ORDER_UPDATED", "PurchaseOrder", id, actor.userId(),
                    Map.of("poNumber", saved.poNumber(), "before", before,
                            "after", Map.of("supplierId", saved.supplierId(), "totalAmount", saved.totalAmount(),
                                    "itemCount", saved.items().size())), metadata));
            return PurchaseOrderMapper.toResponse(saved, supplier, categoryMap);
        });
    }

    @Override
    public PurchaseOrderResponse changeStatus(AuthenticatedUser actor, long id, PurchaseOrderRequests.ChangeStatus request,
                                              RequestMetadata metadata) {
        PurchaseOrderStatus target = PurchaseOrderStatus.valueOf(request.status());
        return transactions.inTransaction(() -> {
            PurchaseOrder order = orders.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            if (order.status() == target) {
                return toResponse(order);
            }
            if (!order.status().canTransitionViaApiTo(target)) {
                throw new BusinessRuleException("INVALID_STATUS_TRANSITION", "Purchase order " + order.poNumber()
                        + " cannot move from " + order.status() + " to " + target);
            }
            PurchaseOrderStatus before = order.status();
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("poNumber", order.poNumber());
            details.put("before", before.name());
            details.put("after", target.name());
            String auditAction;
            if (target == PurchaseOrderStatus.SUBMITTED) {
                order.submit(now());
                auditAction = "PURCHASE_ORDER_SUBMITTED";
            } else {
                order.cancel(now(), request.reason());
                details.put("reason", order.cancellationReason());
                auditAction = "PURCHASE_ORDER_CANCELLED";
            }
            PurchaseOrder saved = orders.save(order);
            auditLogger.record(new AuditEvent(auditAction, "PurchaseOrder", id, actor.userId(), details, metadata));
            return toResponse(saved);
        });
    }

    @Override
    public PurchaseOrderResponse get(long id) {
        return toResponse(orders.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Override
    public Page<PurchaseOrderResponse> search(Long supplierId, PurchaseOrderStatus status, LocalDate from, LocalDate to,
                                              String term, PageRequest request) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("Query parameter 'from' (" + from + ") must not be after 'to' (" + to + ")");
        }
        Page<PurchaseOrder> page = orders.search(supplierId, status, from, to, term, request);
        if (page.content().isEmpty()) {
            return page.map(ignored -> null);
        }
        Map<Long, Supplier> supplierMap = suppliers.findByIdsIncludingDeleted(
                page.content().stream().map(PurchaseOrder::supplierId).toList());
        Map<Long, FuelCategory> categoryMap = categoriesById();
        return page.map(order -> PurchaseOrderMapper.toResponse(order, supplierMap.get(order.supplierId()), categoryMap));
    }

    private Supplier lockActiveSupplier(long supplierId) {
        Supplier supplier = suppliers.findByIdForUpdate(supplierId)
                .orElseThrow(() -> new ValidationException(List.of(new FieldError("supplierId", "does not exist", null))));
        if (!supplier.status().acceptsPurchaseOrders()) {
            throw new BusinessRuleException("SUPPLIER_INACTIVE", "Supplier " + supplier.code()
                    + " is inactive; reactivate it before placing or updating purchase orders");
        }
        return supplier;
    }

    private static List<PurchaseOrderItem> buildItems(List<PurchaseOrderRequests.Item> rawItems,
                                                      Map<Long, FuelCategory> categoriesById) {
        List<PurchaseOrderItem> built = new ArrayList<>(rawItems.size());
        Set<Long> seenFuelIds = new HashSet<>();
        for (int i = 0; i < rawItems.size(); i++) {
            PurchaseOrderRequests.Item req = rawItems.get(i);
            long fuelId = req.fuelCategoryId();
            FuelCategory category = categoriesById.get(fuelId);
            if (category == null) {
                throw new ValidationException(List.of(new FieldError("items[" + i + "].fuelCategoryId", "does not exist", null)));
            }
            if (!category.isActive()) {
                throw new BusinessRuleException("FUEL_CATEGORY_INACTIVE", "Fuel category " + category.code()
                        + " is inactive and cannot be ordered");
            }
            if (!seenFuelIds.add(fuelId)) {
                throw new ValidationException(List.of(new FieldError("items[" + i + "].fuelCategoryId",
                        "duplicate fuel category in purchase order", null)));
            }
            built.add(PurchaseOrderItem.of(i + 1, fuelId, req.quantityLitres(), req.unitPrice(), req.taxRate()));
        }
        return built;
    }

    private static void validateDeliveryDate(LocalDate orderDate, LocalDate expectedDeliveryDate) {
        if (expectedDeliveryDate != null && expectedDeliveryDate.isBefore(orderDate)) {
            throw new ValidationException(List.of(new FieldError("expectedDeliveryDate",
                    "must not be before orderDate (" + orderDate + ")", null)));
        }
    }

    private Map<Long, FuelCategory> categoriesById() {
        return categories.findAll().stream().collect(Collectors.toMap(FuelCategory::id, Function.identity()));
    }

    private PurchaseOrderResponse toResponse(PurchaseOrder order) {
        Map<Long, Supplier> supplierMap = suppliers.findByIdsIncludingDeleted(List.of(order.supplierId()));
        return PurchaseOrderMapper.toResponse(order, supplierMap.get(order.supplierId()), categoriesById());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static PurchaseOrder saveWithUniqueCheck(String poNumber, java.util.function.Supplier<PurchaseOrder> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE
                    && "purchase_orders_po_number_key".equals(e.constraint())) {
                throw duplicatePoNumber(poNumber);
            }
            throw e;
        }
    }

    private static DuplicateResourceException duplicatePoNumber(String poNumber) {
        return new DuplicateResourceException("PurchaseOrder", "poNumber", poNumber);
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("PurchaseOrder", id);
    }
}
