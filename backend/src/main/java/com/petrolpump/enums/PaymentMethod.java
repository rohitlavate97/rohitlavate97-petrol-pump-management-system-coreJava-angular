package com.petrolpump.enums;

/** Supported payment tenders for customer sales; matches {@code payments_method_check}. */
public enum PaymentMethod {
    CASH(false),
    UPI(true),
    CARD(true);

    private final boolean referenceRequired;

    PaymentMethod(boolean referenceRequired) {
        this.referenceRequired = referenceRequired;
    }

    /** Whether a non-blank payment reference (UTR, card approval/RRN) is mandatory. */
    public boolean requiresReference() {
        return referenceRequired;
    }
}
