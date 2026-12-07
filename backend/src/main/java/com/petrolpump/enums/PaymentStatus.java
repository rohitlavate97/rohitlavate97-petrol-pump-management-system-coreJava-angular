package com.petrolpump.enums;

import java.util.Objects;

/**
 * Settlement status of a supplier purchase invoice; matches {@code fuel_purchases_payment_status_check}.
 * Once {@link #PAID}, a purchase is settled and cannot move back to {@link #UNPAID} or {@link #PARTIALLY_PAID}.
 */
public enum PaymentStatus {
    UNPAID(true),
    PARTIALLY_PAID(true),
    PAID(false);

    private final boolean payable;

    PaymentStatus(boolean payable) {
        this.payable = payable;
    }

    /** Whether further payments may still be recorded against this invoice. */
    public boolean isPayable() {
        return payable;
    }

    /** Allowed status transitions; settled ({@link #PAID}) invoices only allow an idempotent {@code PAID}. */
    public boolean canTransitionTo(PaymentStatus target) {
        Objects.requireNonNull(target, "target");
        if (this == target) {
            return true;
        }
        return switch (this) {
            case UNPAID -> target == PARTIALLY_PAID || target == PAID;
            case PARTIALLY_PAID -> target == PAID;
            case PAID -> false;
        };
    }
}
