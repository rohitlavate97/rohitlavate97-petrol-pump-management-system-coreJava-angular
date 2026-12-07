package com.petrolpump.entity;

import com.petrolpump.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Rebuilds stored {@link FuelPurchase} rows for JDBC and test row mappers. */
public final class FuelPurchaseRestorer {

    private FuelPurchaseRestorer() {
        throw new AssertionError("Utility class");
    }

    public static FuelPurchase restore(long id, long supplierId, Long purchaseOrderId, long fuelCategoryId, long tankId,
                                       String invoiceNumber, LocalDate invoiceDate, BigDecimal quantityLitres,
                                       BigDecimal unitPrice, BigDecimal taxRate, PaymentStatus paymentStatus,
                                       BigDecimal paidAmount, String paymentReference, Instant paidAt, String notes,
                                       Instant receivedAt, long receivedBy, Long updatedBy, Instant createdAt,
                                       Instant updatedAt) {
        FuelPurchase purchase = new FuelPurchase(supplierId, purchaseOrderId, fuelCategoryId, tankId, invoiceNumber,
                invoiceDate, quantityLitres, unitPrice, taxRate, PaymentStatus.UNPAID, BigDecimal.ZERO,
                null, notes, receivedAt, receivedBy);
        purchase.restorePaymentState(paymentStatus, paidAmount, paymentReference, paidAt, updatedBy);
        purchase.assignId(id);
        purchase.markCreated(createdAt);
        purchase.markUpdated(updatedAt);
        return purchase;
    }
}
