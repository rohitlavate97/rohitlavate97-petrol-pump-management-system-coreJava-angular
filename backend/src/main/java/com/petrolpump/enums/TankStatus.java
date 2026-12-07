package com.petrolpump.enums;

/** Operational state of a fuel tank; matches {@code fuel_tanks_status_check}. */
public enum TankStatus {
    /** In service: can receive and dispense. */
    ACTIVE,
    /** Temporarily out of service (cleaning, inspection). */
    MAINTENANCE,
    /** Not in use. */
    INACTIVE
}
