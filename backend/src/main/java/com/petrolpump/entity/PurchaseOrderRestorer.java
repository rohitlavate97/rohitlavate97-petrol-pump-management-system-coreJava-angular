package com.petrolpump.entity;

import com.petrolpump.enums.PurchaseOrderStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Rebuilds stored purchase orders with their items for row mappers. */
public final class PurchaseOrderRestorer {

    private PurchaseOrderRestorer() {
        throw new AssertionError("Utility class");
    }

    public static PurchaseOrder restore(long id, String poNumber, long supplierId, LocalDate orderDate,
                                        LocalDate expectedDeliveryDate, PurchaseOrderStatus status, String notes,
                                        long createdBy, Instant submittedAt, Instant cancelledAt,
                                        String cancellationReason, Instant createdAt, Instant updatedAt,
                                        List<PurchaseOrderItem> items) {
        PurchaseOrder order = new PurchaseOrder(poNumber, supplierId, orderDate, expectedDeliveryDate, notes, createdBy, items);
        order.restoreState(status, submittedAt, cancelledAt, cancellationReason);
        order.assignId(id);
        order.markCreated(createdAt);
        order.markUpdated(updatedAt);
        return order;
    }
}
