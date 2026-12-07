package com.petrolpump.entity;

import com.petrolpump.enums.PurchaseOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * A fuel purchase order placed with a supplier (tables {@code purchase_orders} and
 * {@code purchase_order_items}).
 *
 * <p>Totals ({@code taxableAmount}, {@code taxAmount}, {@code totalAmount}) are always derived from
 * the line items and cannot drift.
 */
public final class PurchaseOrder extends BaseEntity {

    public static final int MAX_ITEMS = 50;

    private final String poNumber;
    private long supplierId;
    private LocalDate orderDate;
    private LocalDate expectedDeliveryDate;
    private PurchaseOrderStatus status = PurchaseOrderStatus.DRAFT;
    private BigDecimal taxableAmount;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;
    private String notes;
    private final long createdBy;
    private Instant submittedAt;
    private Instant cancelledAt;
    private String cancellationReason;
    private List<PurchaseOrderItem> items;

    public PurchaseOrder(String poNumber, long supplierId, LocalDate orderDate, LocalDate expectedDeliveryDate,
                         String notes, long createdBy, List<PurchaseOrderItem> items) {
        this.poNumber = normalizePoNumber(poNumber);
        this.createdBy = createdBy;
        applyDetails(supplierId, orderDate, expectedDeliveryDate, notes, items);
    }

    public PurchaseOrder(PurchaseOrder source) {
        super(source);
        this.poNumber = source.poNumber;
        this.supplierId = source.supplierId;
        this.orderDate = source.orderDate;
        this.expectedDeliveryDate = source.expectedDeliveryDate;
        this.status = source.status;
        this.taxableAmount = source.taxableAmount;
        this.taxAmount = source.taxAmount;
        this.totalAmount = source.totalAmount;
        this.notes = source.notes;
        this.createdBy = source.createdBy;
        this.submittedAt = source.submittedAt;
        this.cancelledAt = source.cancelledAt;
        this.cancellationReason = source.cancellationReason;
        this.items = source.items;
    }

    public static String normalizePoNumber(String poNumber) {
        if (poNumber == null || poNumber.isBlank()) {
            throw new IllegalArgumentException("poNumber must not be blank");
        }
        return poNumber.strip().toUpperCase(Locale.ROOT);
    }

    /**
     * Replaces details and line items of a {@link PurchaseOrderStatus#DRAFT} order.
     *
     * @throws IllegalStateException if the order is no longer a draft
     */
    public void updateDraft(long supplierId, LocalDate orderDate, LocalDate expectedDeliveryDate, String notes,
                            List<PurchaseOrderItem> items) {
        if (!status.isEditable()) {
            throw new IllegalStateException("purchase order " + poNumber + " is " + status + " and cannot be edited");
        }
        applyDetails(supplierId, orderDate, expectedDeliveryDate, notes, items);
    }

    private void applyDetails(long supplierId, LocalDate orderDate, LocalDate expectedDeliveryDate, String notes,
                              List<PurchaseOrderItem> newItems) {
        Objects.requireNonNull(orderDate, "orderDate");
        if (expectedDeliveryDate != null && expectedDeliveryDate.isBefore(orderDate)) {
            throw new IllegalArgumentException("expectedDeliveryDate (" + expectedDeliveryDate
                    + ") must not be before orderDate (" + orderDate + ")");
        }
        Objects.requireNonNull(newItems, "items");
        if (newItems.isEmpty() || newItems.size() > MAX_ITEMS) {
            throw new IllegalArgumentException("a purchase order must contain between 1 and " + MAX_ITEMS + " items");
        }
        Set<Long> seenFuels = new HashSet<>();
        BigDecimal taxableSum = BigDecimal.ZERO.setScale(PurchaseOrderItem.MONEY_SCALE);
        BigDecimal taxSum = BigDecimal.ZERO.setScale(PurchaseOrderItem.MONEY_SCALE);
        for (int i = 0; i < newItems.size(); i++) {
            PurchaseOrderItem item = Objects.requireNonNull(newItems.get(i), "item");
            if (item.lineNumber() != i + 1) {
                throw new IllegalArgumentException("item line numbers must be sequential starting at 1");
            }
            if (!seenFuels.add(item.fuelCategoryId())) {
                throw new IllegalArgumentException("duplicate fuelCategoryId " + item.fuelCategoryId() + " in purchase order");
            }
            taxableSum = taxableSum.add(item.taxableAmount());
            taxSum = taxSum.add(item.taxAmount());
        }
        this.supplierId = supplierId;
        this.orderDate = orderDate;
        this.expectedDeliveryDate = expectedDeliveryDate;
        this.notes = notes == null || notes.isBlank() ? null : notes.strip();
        this.items = List.copyOf(newItems);
        this.taxableAmount = taxableSum;
        this.taxAmount = taxSum;
        this.totalAmount = taxableSum.add(taxSum);
    }

    public void submit(Instant at) {
        if (!status.canTransitionViaApiTo(PurchaseOrderStatus.SUBMITTED)) {
            throw new IllegalStateException("purchase order " + poNumber + " cannot be submitted from " + status);
        }
        this.status = PurchaseOrderStatus.SUBMITTED;
        this.submittedAt = Objects.requireNonNull(at, "submittedAt");
    }

    public void cancel(Instant at, String reason) {
        if (!status.canTransitionViaApiTo(PurchaseOrderStatus.CANCELLED)) {
            throw new IllegalStateException("purchase order " + poNumber + " cannot be cancelled from " + status);
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("cancellation reason must not be blank");
        }
        this.status = PurchaseOrderStatus.CANCELLED;
        this.cancelledAt = Objects.requireNonNull(at, "cancelledAt");
        this.cancellationReason = reason.strip();
    }

    /** Advances delivery progress to {@link PurchaseOrderStatus#PARTIALLY_RECEIVED} or {@link PurchaseOrderStatus#RECEIVED}. */
    public void markReceived(boolean fullyReceived) {
        if (!status.acceptsDelivery()) {
            throw new IllegalStateException("purchase order " + poNumber + " cannot receive deliveries from " + status);
        }
        this.status = fullyReceived ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED;
    }

    /** Package-private: restores stored status and audit timestamps for row mappers. */
    void restoreState(PurchaseOrderStatus status, Instant submittedAt, Instant cancelledAt, String cancellationReason) {
        this.status = Objects.requireNonNull(status, "status");
        this.submittedAt = submittedAt;
        this.cancelledAt = cancelledAt;
        this.cancellationReason = cancellationReason == null || cancellationReason.isBlank() ? null : cancellationReason.strip();
    }

    /** Package-private: replaces loaded items list after database assignment of item ids. */
    void replacePersistedItems(List<PurchaseOrderItem> persistedItems) {
        this.items = List.copyOf(persistedItems);
    }

    public String poNumber() {
        return poNumber;
    }

    public long supplierId() {
        return supplierId;
    }

    public LocalDate orderDate() {
        return orderDate;
    }

    public LocalDate expectedDeliveryDate() {
        return expectedDeliveryDate;
    }

    public PurchaseOrderStatus status() {
        return status;
    }

    public BigDecimal taxableAmount() {
        return taxableAmount;
    }

    public BigDecimal taxAmount() {
        return taxAmount;
    }

    public BigDecimal totalAmount() {
        return totalAmount;
    }

    public String notes() {
        return notes;
    }

    public long createdBy() {
        return createdBy;
    }

    public Instant submittedAt() {
        return submittedAt;
    }

    public Instant cancelledAt() {
        return cancelledAt;
    }

    public String cancellationReason() {
        return cancellationReason;
    }

    public List<PurchaseOrderItem> items() {
        return items;
    }
}
