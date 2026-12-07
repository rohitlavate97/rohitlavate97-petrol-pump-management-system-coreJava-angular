package com.petrolpump.dto.purchasing;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Request bodies for receiving fuel deliveries and recording supplier payments. */
public final class FuelPurchaseRequests {

    private FuelPurchaseRequests() {
        throw new AssertionError("Holder class");
    }

    /**
     * {@code POST /fuel-purchases}: records a received delivery, adds tank stock, appends a
     * {@code PURCHASE} ledger entry, and advances any linked purchase order.
     *
     * @param purchaseOrderId  optional; when omitted, records an ad-hoc direct delivery
     * @param fuelCategoryId   optional; defaults to the destination tank's fuel category when omitted
     * @param invoiceDate      optional; defaults to today in the business time zone
     * @param taxRate          optional; defaults to {@code 0.00}
     * @param paymentStatus    optional; defaults to {@code UNPAID}
     */
    public record Receive(Long supplierId, Long purchaseOrderId, Long fuelCategoryId, Long tankId,
                          String invoiceNumber, LocalDate invoiceDate, BigDecimal quantityLitres,
                          BigDecimal unitPrice, BigDecimal taxRate, String paymentStatus,
                          BigDecimal paidAmount, String paymentReference, String notes) {
    }

    /** {@code PATCH /fuel-purchases/{id}/payment-status}: transitions invoice settlement status and amount. */
    public record UpdatePaymentStatus(String paymentStatus, BigDecimal paidAmount, String paymentReference) {
    }
}
