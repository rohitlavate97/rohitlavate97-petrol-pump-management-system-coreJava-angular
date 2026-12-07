package com.petrolpump.enums;

/**
 * Lifecycle state of a fuel {@code Sale}; matches {@code sales_status_check}.
 * Cancellations are one-way: once {@link #CANCELLED}, stock has been returned to tanks and
 * the sale is immutable.
 */
public enum SaleStatus {
    COMPLETED(true),
    CANCELLED(false);

    private final boolean cancellable;

    SaleStatus(boolean cancellable) {
        this.cancellable = cancellable;
    }

    /** Whether {@code POST /sales/{id}/cancel} may reverse this sale. */
    public boolean canCancel() {
        return cancellable;
    }
}
