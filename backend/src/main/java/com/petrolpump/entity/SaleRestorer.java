package com.petrolpump.entity;

import com.petrolpump.enums.SaleStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Rebuilds persisted {@link Sale} rows with their {@link SaleItem} and {@link Payment} collections. */
public final class SaleRestorer {

    private SaleRestorer() {
        throw new AssertionError("Utility class");
    }

    public static Sale restore(long id, String saleNumber, String idempotencyKey, String requestHash,
                               Instant saleTime, LocalDate businessDate, Long customerId,
                               Long attendantEmployeeId, long shiftId, SaleStatus status,
                               Instant cancelledAt, Long cancelledBy, String cancellationReason,
                               long createdBy, Instant createdAt, Instant updatedAt,
                               List<SaleItem> items, List<Payment> payments) {
        Sale sale = new Sale(saleNumber, idempotencyKey, requestHash, saleTime, businessDate,
                customerId, attendantEmployeeId, shiftId, createdBy, items, payments);
        sale.restoreCancellation(status, cancelledAt, cancelledBy, cancellationReason);
        sale.assignId(id);
        sale.markCreated(createdAt);
        sale.markUpdated(updatedAt);
        return sale;
    }
}
