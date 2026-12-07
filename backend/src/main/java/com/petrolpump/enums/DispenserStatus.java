package com.petrolpump.enums;

/**
 * Operational state of a dispenser; matches {@code dispensers_status_check}.
 * Each state says what the machine may do, so callers ask the status instead of comparing names.
 */
public enum DispenserStatus {
    /** In service: its active nozzles can sell fuel. */
    ACTIVE(true, true),
    /** Out of service for repair or calibration; nozzles can still be fitted and tested. */
    MAINTENANCE(false, true),
    /** Decommissioned: no sales and no new nozzles until reactivated. */
    INACTIVE(false, false);

    private final boolean canDispense;
    private final boolean acceptsNewNozzles;

    DispenserStatus(boolean canDispense, boolean acceptsNewNozzles) {
        this.canDispense = canDispense;
        this.acceptsNewNozzles = acceptsNewNozzles;
    }

    /** Whether sales may be recorded on this dispenser's nozzles. */
    public boolean canDispense() {
        return canDispense;
    }

    /** Whether nozzles may be added to the dispenser (Phase 11B). */
    public boolean acceptsNewNozzles() {
        return acceptsNewNozzles;
    }
}
