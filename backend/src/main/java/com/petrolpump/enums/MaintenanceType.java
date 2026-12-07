package com.petrolpump.enums;

/** Category of maintenance performed on a fuel nozzle; matches {@code nozzle_maintenance_logs_type_check}. */
public enum MaintenanceType {
    /** Meter accuracy testing and weights-and-measures calibration. */
    CALIBRATION,
    /** Strainer, spout and filter cleaning. */
    CLEANING,
    /** Routine safety, leak and pressure inspection. */
    INSPECTION,
    /** Scheduled preventive servicing. */
    PREVENTIVE,
    /** Corrective repair of valves, seals, swivels or hoses. */
    REPAIR,
    /** Full nozzle, hose or breakaway assembly replacement. */
    REPLACEMENT
}
