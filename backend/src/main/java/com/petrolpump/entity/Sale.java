package com.petrolpump.entity;

import com.petrolpump.enums.SaleStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * A POS fuel sale header (table {@code sales}) owning immutable {@link SaleItem} and
 * {@link Payment} collections.
 *
 * <p>{@code totalAmount == sum(items.lineAmount) == sum(payments.amount)} is checked at
 * construction time so partially paid or mismatched bills can never exist in the domain.
 */
public final class Sale extends BaseEntity {

    public static final int MAX_ITEMS = 20;
    public static final int MAX_PAYMENTS = 5;
    public static final int MAX_SALE_NUMBER_LENGTH = 30;
    public static final int MIN_CANCEL_REASON_LENGTH = 3;
    public static final int MAX_CANCEL_REASON_LENGTH = 500;

    private final String saleNumber;
    private final String idempotencyKey;
    private final String requestHash;
    private final Instant saleTime;
    private final LocalDate businessDate;
    private final Long customerId;
    private final Long attendantEmployeeId;
    private final long shiftId;
    private final BigDecimal totalAmount;
    private SaleStatus status = SaleStatus.COMPLETED;
    private Instant cancelledAt;
    private Long cancelledBy;
    private String cancellationReason;
    private final long createdBy;
    private List<SaleItem> items;
    private List<Payment> payments;

    public Sale(String saleNumber, String idempotencyKey, String requestHash, Instant saleTime, LocalDate businessDate,
                Long customerId, Long attendantEmployeeId, long shiftId, long createdBy,
                List<SaleItem> items, List<Payment> payments) {
        this.saleNumber = normalizeSaleNumber(saleNumber);
        this.idempotencyKey = cleanOptional(idempotencyKey);
        this.requestHash = cleanOptional(requestHash);
        if ((this.idempotencyKey == null) != (this.requestHash == null)) {
            throw new IllegalArgumentException("idempotencyKey and requestHash must both be set or both null");
        }
        this.saleTime = Objects.requireNonNull(saleTime, "saleTime");
        this.businessDate = Objects.requireNonNull(businessDate, "businessDate");
        this.customerId = customerId;
        this.attendantEmployeeId = attendantEmployeeId;
        this.shiftId = shiftId;
        this.createdBy = createdBy;
        this.items = validatedItems(items);
        this.totalAmount = this.items.stream().map(SaleItem::lineAmount)
                .reduce(BigDecimal.ZERO.setScale(SaleItem.MONEY_SCALE), BigDecimal::add);
        this.payments = validatedPayments(payments, this.totalAmount);
    }

    public Sale(Sale source) {
        super(source);
        this.saleNumber = source.saleNumber;
        this.idempotencyKey = source.idempotencyKey;
        this.requestHash = source.requestHash;
        this.saleTime = source.saleTime;
        this.businessDate = source.businessDate;
        this.customerId = source.customerId;
        this.attendantEmployeeId = source.attendantEmployeeId;
        this.shiftId = source.shiftId;
        this.totalAmount = source.totalAmount;
        this.status = source.status;
        this.cancelledAt = source.cancelledAt;
        this.cancelledBy = source.cancelledBy;
        this.cancellationReason = source.cancellationReason;
        this.createdBy = source.createdBy;
        this.items = source.items;
        this.payments = source.payments;
    }

    public static String normalizeSaleNumber(String saleNumber) {
        if (saleNumber == null || saleNumber.isBlank()) {
            throw new IllegalArgumentException("saleNumber must not be blank");
        }
        String normalized = saleNumber.strip().toUpperCase(Locale.ROOT);
        if (normalized.length() > MAX_SALE_NUMBER_LENGTH) {
            throw new IllegalArgumentException("saleNumber must not exceed " + MAX_SALE_NUMBER_LENGTH + " characters");
        }
        return normalized;
    }

    /**
     * Cancels a completed sale once. Stock reversal and ledger entries happen in the service
     * transaction alongside this state change.
     *
     * @throws IllegalStateException    if the sale was already cancelled
     * @throws IllegalArgumentException if {@code reason} has fewer than 3 or more than 500 chars
     */
    public void cancel(Instant at, long actorUserId, String reason) {
        if (!status.canCancel()) {
            throw new IllegalStateException("sale " + saleNumber + " is already " + status);
        }
        String cleaned = cleanOptional(reason);
        if (cleaned == null
                || cleaned.codePointCount(0, cleaned.length()) < MIN_CANCEL_REASON_LENGTH
                || cleaned.codePointCount(0, cleaned.length()) > MAX_CANCEL_REASON_LENGTH) {
            throw new IllegalArgumentException("cancellation reason must be between "
                    + MIN_CANCEL_REASON_LENGTH + " and " + MAX_CANCEL_REASON_LENGTH + " characters");
        }
        this.status = SaleStatus.CANCELLED;
        this.cancelledAt = Objects.requireNonNull(at, "cancelledAt");
        this.cancelledBy = actorUserId;
        this.cancellationReason = cleaned;
    }

    void restoreCancellation(SaleStatus status, Instant cancelledAt, Long cancelledBy, String cancellationReason) {
        this.status = Objects.requireNonNull(status, "status");
        this.cancelledAt = cancelledAt;
        this.cancelledBy = cancelledBy;
        this.cancellationReason = cleanOptional(cancellationReason);
    }

    void replacePersistedChildren(List<SaleItem> persistedItems, List<Payment> persistedPayments) {
        this.items = List.copyOf(persistedItems);
        this.payments = List.copyOf(persistedPayments);
    }

    private static List<SaleItem> validatedItems(List<SaleItem> raw) {
        Objects.requireNonNull(raw, "items");
        if (raw.isEmpty() || raw.size() > MAX_ITEMS) {
            throw new IllegalArgumentException("a sale must contain between 1 and " + MAX_ITEMS + " items");
        }
        Set<Long> seenNozzles = new HashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            SaleItem item = Objects.requireNonNull(raw.get(i), "item");
            if (item.lineNumber() != i + 1) {
                throw new IllegalArgumentException("sale item line numbers must be sequential starting at 1");
            }
            if (!seenNozzles.add(item.nozzleId())) {
                throw new IllegalArgumentException("duplicate nozzleId " + item.nozzleId() + " in sale");
            }
        }
        return List.copyOf(raw);
    }

    private static List<Payment> validatedPayments(List<Payment> raw, BigDecimal expectedTotal) {
        Objects.requireNonNull(raw, "payments");
        if (raw.isEmpty() || raw.size() > MAX_PAYMENTS) {
            throw new IllegalArgumentException("a sale must contain between 1 and " + MAX_PAYMENTS + " payments");
        }
        BigDecimal paidSum = BigDecimal.ZERO.setScale(SaleItem.MONEY_SCALE);
        for (int i = 0; i < raw.size(); i++) {
            Payment payment = Objects.requireNonNull(raw.get(i), "payment");
            if (payment.lineNumber() != i + 1) {
                throw new IllegalArgumentException("payment line numbers must be sequential starting at 1");
            }
            paidSum = paidSum.add(payment.amount());
        }
        if (paidSum.compareTo(expectedTotal) != 0) {
            throw new IllegalArgumentException("sum of payments (" + paidSum + ") must equal sale totalAmount ("
                    + expectedTotal + ")");
        }
        return List.copyOf(raw);
    }

    private static String cleanOptional(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public String saleNumber() {
        return saleNumber;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public String requestHash() {
        return requestHash;
    }

    public Instant saleTime() {
        return saleTime;
    }

    public LocalDate businessDate() {
        return businessDate;
    }

    public Long customerId() {
        return customerId;
    }

    public Long attendantEmployeeId() {
        return attendantEmployeeId;
    }

    public long shiftId() {
        return shiftId;
    }

    public BigDecimal totalAmount() {
        return totalAmount;
    }

    public SaleStatus status() {
        return status;
    }

    public Instant cancelledAt() {
        return cancelledAt;
    }

    public Long cancelledBy() {
        return cancelledBy;
    }

    public String cancellationReason() {
        return cancellationReason;
    }

    public long createdBy() {
        return createdBy;
    }

    public List<SaleItem> items() {
        return items;
    }

    public List<Payment> payments() {
        return payments;
    }
}
