package com.petrolpump.enums;

/** Operational state of a fuel supplier; matches {@code suppliers_status_check}. */
public enum SupplierStatus {
    /** Active supplier; may receive new purchase orders and fuel deliveries. */
    ACTIVE(true),
    /** Temporarily inactive; kept for history, refuses new orders and deliveries. */
    INACTIVE(false);

    private final boolean acceptsPurchaseOrders;

    SupplierStatus(boolean acceptsPurchaseOrders) {
        this.acceptsPurchaseOrders = acceptsPurchaseOrders;
    }

    /** Whether new purchase orders and deliveries may be recorded for this supplier. */
    public boolean acceptsPurchaseOrders() {
        return acceptsPurchaseOrders;
    }
}
