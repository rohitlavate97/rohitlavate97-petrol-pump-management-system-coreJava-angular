package com.petrolpump.enums;

import java.util.Objects;

/**
 * Lifecycle state of a fuel purchase order; matches {@code purchase_orders_status_check}.
 *
 * <p>Drafts are editable and move to {@link #SUBMITTED} or {@link #CANCELLED}; submitted orders may
 * be cancelled before deliveries arrive, or advance through {@link #PARTIALLY_RECEIVED} and
 * {@link #RECEIVED} as fuel deliveries are recorded (Phase 12B).
 */
public enum PurchaseOrderStatus {
    DRAFT(true, true),
    SUBMITTED(false, true),
    PARTIALLY_RECEIVED(false, true),
    RECEIVED(false, false),
    CANCELLED(false, false);

    private final boolean editable;
    private final boolean open;

    PurchaseOrderStatus(boolean editable, boolean open) {
        this.editable = editable;
        this.open = open;
    }

    /** Whether line items and header details may still be edited. */
    public boolean isEditable() {
        return editable;
    }

    /** Whether this order is still open (pins its supplier from deletion). */
    public boolean isOpen() {
        return open;
    }

    /** Direct user-driven transitions via {@code PATCH /purchase-orders/{id}/status}. */
    public boolean canTransitionViaApiTo(PurchaseOrderStatus target) {
        Objects.requireNonNull(target, "target");
        return switch (this) {
            case DRAFT -> target == SUBMITTED || target == CANCELLED;
            case SUBMITTED -> target == CANCELLED;
            case PARTIALLY_RECEIVED, RECEIVED, CANCELLED -> false;
        };
    }

    /** Whether deliveries (Phase 12B) may be received against this order. */
    public boolean acceptsDelivery() {
        return this == SUBMITTED || this == PARTIALLY_RECEIVED;
    }
}
