package com.petrolpump.entity;

import com.petrolpump.enums.PaymentStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;

/**
 * A received fuel delivery and supplier purchase invoice (table {@code fuel_purchases}).
 *
 * <p>Quantities preserve 3 decimal places, money and tax rates preserve 2 decimal places,
 * {@code totalAmount == taxableAmount + taxAmount} is invariant, and {@code paidAmount} stays
 * consistent with {@link PaymentStatus}.
 */
public final class FuelPurchase extends BaseEntity {

    public static final int QUANTITY_SCALE = FuelTank.LITRE_SCALE;
    public static final int MONEY_SCALE = 2;
    public static final int MAX_INVOICE_LENGTH = 50;
    public static final BigDecimal MAX_TAX_RATE = PurchaseOrderItem.MAX_TAX_RATE;

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);

    private final long supplierId;
    private final Long purchaseOrderId;
    private final long fuelCategoryId;
    private final long tankId;
    private final String invoiceNumber;
    private final LocalDate invoiceDate;
    private final BigDecimal quantityLitres;
    private final BigDecimal unitPrice;
    private final BigDecimal taxRate;
    private final BigDecimal taxableAmount;
    private final BigDecimal taxAmount;
    private final BigDecimal totalAmount;
    private PaymentStatus paymentStatus;
    private BigDecimal paidAmount;
    private String paymentReference;
    private Instant paidAt;
    private final String notes;
    private final Instant receivedAt;
    private final long receivedBy;
    private Long updatedBy;

    public FuelPurchase(long supplierId, Long purchaseOrderId, long fuelCategoryId, long tankId, String invoiceNumber,
                        LocalDate invoiceDate, BigDecimal quantityLitres, BigDecimal unitPrice, BigDecimal taxRate,
                        PaymentStatus paymentStatus, BigDecimal paidAmount, String paymentReference, String notes,
                        Instant receivedAt, long receivedBy) {
        this.supplierId = supplierId;
        this.purchaseOrderId = purchaseOrderId;
        this.fuelCategoryId = fuelCategoryId;
        this.tankId = tankId;
        this.invoiceNumber = normalizeInvoiceNumber(invoiceNumber);
        this.invoiceDate = Objects.requireNonNull(invoiceDate, "invoiceDate");
        this.quantityLitres = scaledPositive(quantityLitres, QUANTITY_SCALE, "quantityLitres");
        this.unitPrice = scaledPositive(unitPrice, MONEY_SCALE, "unitPrice");
        this.taxRate = scaledNonNegative(taxRate == null ? BigDecimal.ZERO : taxRate, MONEY_SCALE, "taxRate");
        if (this.taxRate.compareTo(MAX_TAX_RATE) > 0) {
            throw new IllegalArgumentException("taxRate must not exceed " + MAX_TAX_RATE);
        }
        this.taxableAmount = this.quantityLitres.multiply(this.unitPrice).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        if (this.taxableAmount.signum() <= 0) {
            throw new IllegalArgumentException("taxableAmount must be greater than 0");
        }
        this.taxAmount = this.taxableAmount.multiply(this.taxRate).divide(ONE_HUNDRED, MONEY_SCALE, RoundingMode.HALF_UP);
        this.totalAmount = this.taxableAmount.add(this.taxAmount);
        this.notes = cleanBlank(notes);
        this.receivedAt = Objects.requireNonNull(receivedAt, "receivedAt");
        this.receivedBy = receivedBy;

        PaymentStatus initialStatus = paymentStatus == null ? PaymentStatus.UNPAID : paymentStatus;
        applyPayment(initialStatus, paidAmount, paymentReference, initialStatus == PaymentStatus.UNPAID ? null : this.receivedAt);
    }

    public FuelPurchase(FuelPurchase source) {
        super(source);
        this.supplierId = source.supplierId;
        this.purchaseOrderId = source.purchaseOrderId;
        this.fuelCategoryId = source.fuelCategoryId;
        this.tankId = source.tankId;
        this.invoiceNumber = source.invoiceNumber;
        this.invoiceDate = source.invoiceDate;
        this.quantityLitres = source.quantityLitres;
        this.unitPrice = source.unitPrice;
        this.taxRate = source.taxRate;
        this.taxableAmount = source.taxableAmount;
        this.taxAmount = source.taxAmount;
        this.totalAmount = source.totalAmount;
        this.paymentStatus = source.paymentStatus;
        this.paidAmount = source.paidAmount;
        this.paymentReference = source.paymentReference;
        this.paidAt = source.paidAt;
        this.notes = source.notes;
        this.receivedAt = source.receivedAt;
        this.receivedBy = source.receivedBy;
        this.updatedBy = source.updatedBy;
    }

    /** Strips and upper-cases supplier invoice numbers to match {@code fuel_purchases_invoice_upper}. */
    public static String normalizeInvoiceNumber(String invoiceNumber) {
        if (invoiceNumber == null || invoiceNumber.isBlank()) {
            throw new IllegalArgumentException("invoiceNumber must not be blank");
        }
        String normalized = invoiceNumber.strip().toUpperCase(Locale.ROOT);
        if (normalized.length() > MAX_INVOICE_LENGTH) {
            throw new IllegalArgumentException("invoiceNumber must not exceed " + MAX_INVOICE_LENGTH + " characters");
        }
        return normalized;
    }

    /**
     * Records a supplier payment update.
     *
     * @throws IllegalStateException if {@link PaymentStatus#canTransitionTo(PaymentStatus)} rejects {@code targetStatus}
     * @throws IllegalArgumentException if {@code paidAmount} does not match {@code targetStatus} and {@code totalAmount}
     */
    public void updatePayment(PaymentStatus targetStatus, BigDecimal paidAmount, String paymentReference,
                              Instant at, long updatedBy) {
        Objects.requireNonNull(targetStatus, "paymentStatus");
        if (!this.paymentStatus.canTransitionTo(targetStatus)) {
            throw new IllegalStateException("payment status cannot change from " + this.paymentStatus + " to " + targetStatus);
        }
        applyPayment(targetStatus, paidAmount, paymentReference,
                targetStatus == PaymentStatus.UNPAID ? null : Objects.requireNonNull(at, "paidAt"));
        this.updatedBy = updatedBy;
    }

    /** Package-private: restores persisted payment state without re-evaluating transition guards. */
    void restorePaymentState(PaymentStatus paymentStatus, BigDecimal paidAmount, String paymentReference,
                             Instant paidAt, Long updatedBy) {
        Objects.requireNonNull(paymentStatus, "paymentStatus");
        applyPayment(paymentStatus, paidAmount, paymentReference, paidAt);
        this.updatedBy = updatedBy;
    }

    private void applyPayment(PaymentStatus targetStatus, BigDecimal amount, String reference, Instant at) {
        switch (targetStatus) {
            case UNPAID -> {
                if (amount != null && amount.signum() != 0) {
                    throw new IllegalArgumentException("UNPAID purchase must have paidAmount of 0");
                }
                this.paymentStatus = PaymentStatus.UNPAID;
                this.paidAmount = ZERO_MONEY;
                this.paymentReference = cleanBlank(reference);
                this.paidAt = null;
            }
            case PARTIALLY_PAID -> {
                if (amount == null) {
                    throw new IllegalArgumentException("paidAmount is required when paymentStatus is PARTIALLY_PAID");
                }
                BigDecimal scaled = scaledPositive(amount, MONEY_SCALE, "paidAmount");
                if (scaled.compareTo(totalAmount) >= 0) {
                    throw new IllegalArgumentException("PARTIALLY_PAID paidAmount must be less than totalAmount");
                }
                this.paymentStatus = PaymentStatus.PARTIALLY_PAID;
                this.paidAmount = scaled;
                this.paymentReference = cleanBlank(reference);
                this.paidAt = Objects.requireNonNull(at, "paidAt");
            }
            case PAID -> {
                BigDecimal scaled = amount == null ? totalAmount : scaledPositive(amount, MONEY_SCALE, "paidAmount");
                if (scaled.compareTo(totalAmount) != 0) {
                    throw new IllegalArgumentException("PAID paidAmount must equal totalAmount");
                }
                Instant settledAt = this.paymentStatus == PaymentStatus.PAID && this.paidAt != null
                        ? this.paidAt
                        : Objects.requireNonNull(at, "paidAt");
                this.paymentStatus = PaymentStatus.PAID;
                this.paidAmount = totalAmount;
                this.paymentReference = cleanBlank(reference);
                this.paidAt = settledAt;
            }
        }
    }

    private static String cleanBlank(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static BigDecimal scaledPositive(BigDecimal value, int scale, String label) {
        BigDecimal scaled = scaledNonNegative(value, scale, label);
        if (scaled.signum() <= 0) {
            throw new IllegalArgumentException(label + " must be greater than 0");
        }
        return scaled;
    }

    private static BigDecimal scaledNonNegative(BigDecimal value, int scale, String label) {
        Objects.requireNonNull(value, label);
        if (value.signum() < 0) {
            throw new IllegalArgumentException(label + " must not be negative");
        }
        try {
            return value.setScale(scale, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(label + " must have at most " + scale + " decimal places", e);
        }
    }

    public long supplierId() {
        return supplierId;
    }

    public Long purchaseOrderId() {
        return purchaseOrderId;
    }

    public long fuelCategoryId() {
        return fuelCategoryId;
    }

    public long tankId() {
        return tankId;
    }

    public String invoiceNumber() {
        return invoiceNumber;
    }

    public LocalDate invoiceDate() {
        return invoiceDate;
    }

    public BigDecimal quantityLitres() {
        return quantityLitres;
    }

    public BigDecimal unitPrice() {
        return unitPrice;
    }

    public BigDecimal taxRate() {
        return taxRate;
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

    public PaymentStatus paymentStatus() {
        return paymentStatus;
    }

    public BigDecimal paidAmount() {
        return paidAmount;
    }

    public String paymentReference() {
        return paymentReference;
    }

    public Instant paidAt() {
        return paidAt;
    }

    public String notes() {
        return notes;
    }

    public Instant receivedAt() {
        return receivedAt;
    }

    public long receivedBy() {
        return receivedBy;
    }

    public Long updatedBy() {
        return updatedBy;
    }
}
