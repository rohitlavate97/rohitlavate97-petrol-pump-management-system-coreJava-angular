package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.PurchaseOrderItem;
import com.petrolpump.entity.PurchaseOrderRestorer;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/** Test fake enforcing {@code purchase_orders_po_number_key} and assigning persistent line-item ids. */
public class InMemoryPurchaseOrderRepository implements PurchaseOrderRepository {

    private final List<PurchaseOrder> rows = new ArrayList<>();
    private final AtomicLong poSequence = new AtomicLong();
    private final AtomicLong orderIdSequence = new AtomicLong();
    private final AtomicLong itemIdSequence = new AtomicLong();
    private final Clock clock;

    public InMemoryPurchaseOrderRepository(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String nextPoNumber(LocalDate orderDate) {
        return String.format("PO-%d-%04d", orderDate.getYear(), poSequence.incrementAndGet());
    }

    @Override
    public synchronized PurchaseOrder save(PurchaseOrder order) {
        Long self = order.isNew() ? null : order.id();
        if (poNumberTaken(order.poNumber(), self)) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE,
                    "purchase_orders_po_number_key",
                    "duplicate key value violates unique constraint \"purchase_orders_po_number_key\"", null);
        }
        if (order.isNew()) {
            order.assignId(orderIdSequence.incrementAndGet());
            order.markCreated(clock.instant());
        } else {
            if (!rows.removeIf(existing -> existing.id().equals(self))) {
                throw new ResourceNotFoundException("PurchaseOrder", self);
            }
            order.markUpdated(clock.instant());
        }
        List<PurchaseOrderItem> persistedItems = order.items().stream()
                .map(item -> item.id() != null ? item : new PurchaseOrderItem(itemIdSequence.incrementAndGet(),
                        item.lineNumber(), item.fuelCategoryId(), item.quantityLitres(), item.unitPrice(),
                        item.taxRate(), item.taxableAmount(), item.taxAmount(), item.lineTotal()))
                .toList();
        PurchaseOrder stored = PurchaseOrderRestorer.restore(order.id(), order.poNumber(), order.supplierId(),
                order.orderDate(), order.expectedDeliveryDate(), order.status(), order.notes(), order.createdBy(),
                order.submittedAt(), order.cancelledAt(), order.cancellationReason(),
                order.createdAt(), order.updatedAt(), persistedItems);
        rows.add(stored);
        return new PurchaseOrder(stored);
    }

    private boolean poNumberTaken(String poNumber, Long excludingId) {
        String normalized = PurchaseOrder.normalizePoNumber(poNumber);
        return rows.stream().anyMatch(o -> o.poNumber().equals(normalized) && !o.id().equals(excludingId));
    }

    @Override
    public synchronized Optional<PurchaseOrder> findById(long id) {
        return rows.stream().filter(o -> o.id() == id).findFirst().map(PurchaseOrder::new);
    }

    @Override
    public Optional<PurchaseOrder> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public synchronized boolean existsByPoNumber(String poNumber, Long excludingId) {
        return poNumberTaken(poNumber, excludingId);
    }

    @Override
    public Page<PurchaseOrder> search(Long supplierId, PurchaseOrderStatus status, LocalDate from, LocalDate to, String term,
                                      PageRequest request) {
        String needle = term == null || term.isBlank() ? null : term.strip().toUpperCase(Locale.ROOT);
        return page(o -> (supplierId == null || o.supplierId() == supplierId)
                && (status == null || o.status() == status)
                && (from == null || !o.orderDate().isBefore(from))
                && (to == null || !o.orderDate().isAfter(to))
                && (needle == null || o.poNumber().contains(needle)), request);
    }

    private synchronized Page<PurchaseOrder> page(Predicate<PurchaseOrder> filter, PageRequest request) {
        Map<String, Comparator<PurchaseOrder>> comparators = new HashMap<>();
        comparators.put("orderDate", Comparator.comparing(PurchaseOrder::orderDate));
        comparators.put("poNumber", Comparator.comparing(PurchaseOrder::poNumber));
        comparators.put("totalAmount", Comparator.comparing(PurchaseOrder::totalAmount));
        comparators.put("createdAt", Comparator.comparing(PurchaseOrder::createdAt));
        comparators.put("id", Comparator.comparingLong(PurchaseOrder::id));
        Comparator<PurchaseOrder> sort = null;
        for (Sort.Order order : request.sort().orders()) {
            Comparator<PurchaseOrder> comp = comparators.get(order.property());
            if (order.direction() == Sort.Direction.DESC) {
                comp = comp.reversed();
            }
            sort = sort == null ? comp : sort.thenComparing(comp);
        }
        Comparator<PurchaseOrder> tieBreak = Comparator.comparingLong(PurchaseOrder::id);
        Comparator<PurchaseOrder> effective = sort == null ? tieBreak : sort.thenComparing(tieBreak);
        List<PurchaseOrder> matching = rows.stream().filter(filter).sorted(effective).map(PurchaseOrder::new).toList();
        return new Page<>(matching.stream().skip(request.offset()).limit(request.size()).toList(), request, matching.size());
    }

    public synchronized boolean hasOpenOrderForSupplier(long supplierId) {
        return rows.stream().anyMatch(o -> o.supplierId() == supplierId && o.status().isOpen());
    }
}
