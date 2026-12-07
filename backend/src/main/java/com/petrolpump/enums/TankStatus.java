package com.petrolpump.enums;

/** Operational state of a fuel tank; matches {@code fuel_tanks_status_check}. */
public enum TankStatus {
    /** In service: can receive and dispense. */
    ACTIVE(true, true),
    /** Temporarily out of service (cleaning, inspection); nozzles may still be connected. */
    MAINTENANCE(false, true),
    /** Not in use: nothing dispenses from it and no nozzle may be connected to it. */
    INACTIVE(false, false);

    private final boolean canDispense;
    private final boolean canFeedNewNozzles;

    TankStatus(boolean canDispense, boolean canFeedNewNozzles) {
        this.canDispense = canDispense;
        this.canFeedNewNozzles = canFeedNewNozzles;
    }

    /** Whether nozzles drawing from the tank may sell (Phase 11B). */
    public boolean canDispense() {
        return canDispense;
    }

    /** Whether a nozzle may be connected to the tank (Phase 11B). */
    public boolean canFeedNewNozzles() {
        return canFeedNewNozzles;
    }
}
