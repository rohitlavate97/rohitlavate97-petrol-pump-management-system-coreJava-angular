package com.petrolpump.enums;

/** Operational state of a nozzle; matches {@code fuel_nozzles_status_check}. */
public enum NozzleStatus {
    /** In service. */
    ACTIVE(true),
    /** Out of service for repair; its tank link may be changed. */
    MAINTENANCE(false),
    /** Taken out of use; its tank link may be changed. */
    INACTIVE(false);

    private final boolean canDispense;

    NozzleStatus(boolean canDispense) {
        this.canDispense = canDispense;
    }

    /** Whether the nozzle itself may sell fuel (its dispenser and tank must agree too). */
    public boolean canDispense() {
        return canDispense;
    }

    /** Re-plumbing a nozzle to another tank is only allowed while it can't sell. */
    public boolean allowsTankChange() {
        return !canDispense;
    }
}
