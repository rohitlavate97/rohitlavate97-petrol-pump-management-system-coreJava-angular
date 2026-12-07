package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.FuelPurchase;
import com.petrolpump.entity.FuelPurchaseRestorer;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/** Test fake enforcing {@code fuel_purchases_supplier_invoice_key} and PO receipt aggregations. */
public class InMemoryFuelPurchaseRepository implements FuelPurchaseRepository {

    private final List<FuelPurchase> rows = new ArrayList<>();
    private final AtomicLong idSequence = new AtomicLong();
    private final Clock clock;

    public InMemoryFuelPurchaseRepository(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized FuelPurchase save(FuelPurchase purchase) {
        Long self = purchase.isNew() ? null : purchase.id();
        String normalizedInvoice = FuelPurchase.normalizeInvoiceNumber(purchase.invoiceNumber());
        if (rows.stream().anyMatch(existing -> existing.supplierId() == purchase.supplierId()
                && existing.invoiceNumber().equals(normalizedInvoice)
                && !existing.id().equals(self))) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE,
                    "fuel_purchases_supplier_invoice_key",
                    "duplicate key value violates unique constraint \"fuel_purchases_supplier_invoice_key\"", null);
        }
        if (purchase.isNew()) {
            purchase.assignId(idSequence.incrementAndGet());
            purchase.markCreated(clock.instant());
        } else {
            if (!rows.removeIf(existing -> existing.id().equals(self))) {
                throw new ResourceNotFoundException("FuelPurchase", self);
            }
            purchase.markUpdated(clock.instant());
        }
        FuelPurchase stored = FuelPurchaseRestorer.restore(purchase.id(), purchase.supplierId(),
                purchase.purchaseOrderId(), purchase.fuelCategoryId(), purchase.tankId(), purchase.invoiceNumber(),
                purchase.invoiceDate(), purchase.quantityLitres(), purchase.unitPrice(), purchase.taxRate(),
                purchase.paymentStatus(), purchase.paidAmount(), purchase.paymentReference(), purchase.paidAt(),
                purchase.notes(), purchase.receivedAt(), purchase.receivedBy(), purchase.updatedBy(),
                purchase.createdAt(), purchase.updatedAt());
        rows.add(stored);
        return new FuelPurchase(stored);
    }

    @Override
    public synchronized Optional<FuelPurchase> findById(long id) {
        return rows.stream().filter(p -> p.id() == id).findFirst().map(FuelPurchase::new);
    }

    @Override
    public Optional<FuelPurchase> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public synchronized boolean existsBySupplierAndInvoice(long supplierId, String invoiceNumber) {
        String normalized = FuelPurchase.normalizeInvoiceNumber(invoiceNumber);
        return rows.stream().anyMatch(p -> p.supplierId() == supplierId && p.invoiceNumber().equals(normalized));
    }

    @Override
    public synchronized Map<Long, BigDecimal> sumReceivedByFuelForOrder(long purchaseOrderId) {
        Map<Long, BigDecimal> sums = new LinkedHashMap<>();
        rows.stream()
                .filter(p -> Long.valueOf(purchaseOrderId).equals(p.purchaseOrderId()))
                .forEach(p -> sums.merge(p.fuelCategoryId(), p.quantityLitres(), BigDecimal::add));
        return sums;
    }

    @Override
    public Page<FuelPurchase> search(Long supplierId, Long purchaseOrderId, Long fuelCategoryId, Long tankId,
                                     PaymentStatus paymentStatus, LocalDate from, LocalDate to, String term,
                                     PageRequest request) {
        String needle = term == null || term.isBlank() ? null : term.strip().toUpperCase(Locale.ROOT);
        return page(p -> (supplierId == null || p.supplierId() == supplierId)
                && (purchaseOrderId == null || Long.valueOf(purchaseOrderId).equals(p.purchaseOrderId()))
                && (fuelCategoryId == null || p.fuelCategoryId() == fuelCategoryId)
                && (tankId == null || p.tankId() == tankId)
                && (paymentStatus == null || p.paymentStatus() == paymentStatus)
                && (from == null || !p.invoiceDate().isBefore(from))
                && (to == null || !p.invoiceDate().isAfter(to))
                && (needle == null || p.invoiceNumber().contains(needle)), request);
    }

    private synchronized Page<FuelPurchase> page(Predicate<FuelPurchase> filter, PageRequest request) {
        Map<String, Comparator<FuelPurchase>> comparators = new HashMap<>();
        comparators.put("invoiceDate", Comparator.comparing(FuelPurchase::invoiceDate));
        comparators.put("receivedAt", Comparator.comparing(FuelPurchase::receivedAt));
        comparators.put("invoiceNumber", Comparator.comparing(FuelPurchase::invoiceNumber));
        comparators.put("totalAmount", Comparator.comparing(FuelPurchase::totalAmount));
        comparators.put("createdAt", Comparator.comparing(FuelPurchase::createdAt));
        comparators.put("id", Comparator.comparingLong(FuelPurchase::id));
        Comparator<FuelPurchase> sort = null;
        for (Sort.Order order : request.sort().orders()) {
            Comparator<FuelPurchase> comp = comparators.get(order.property());
            if (order.direction() == Sort.Direction.DESC) {
                comp = comp.reversed();
            }
            sort = sort == null ? comp : sort.thenComparing(comp);
        }
        Comparator<FuelPurchase> tieBreak = Comparator.comparingLong(FuelPurchase::id);
        Comparator<FuelPurchase> effective = sort == null ? tieBreak : sort.thenComparing(tieBreak);
        List<FuelPurchase> matching = rows.stream().filter(filter).sorted(effective).map(FuelPurchase::new).toList();
        return new Page<>(matching.stream().skip(request.offset()).limit(request.size()).toList(), request, matching.size());
    }
}
