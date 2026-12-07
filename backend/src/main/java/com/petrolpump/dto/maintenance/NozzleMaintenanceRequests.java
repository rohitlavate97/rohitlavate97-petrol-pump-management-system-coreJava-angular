package com.petrolpump.dto.maintenance;

import java.math.BigDecimal;
import java.time.Instant;

/** Request bodies of the nozzle maintenance endpoints. */
public final class NozzleMaintenanceRequests {

    private NozzleMaintenanceRequests() {
        throw new AssertionError("Holder class");
    }

    /**
     * {@code POST /nozzles/{id}/maintenance}: starts a maintenance log and takes the nozzle out of service.
     *
     * @param maintenanceType one of {@link com.petrolpump.enums.MaintenanceType}
     * @param description     what work is needed (3–500 characters)
     * @param startedAt       optional UTC/offset timestamp; defaults to now
     * @param performedBy     optional technician or vendor name
     */
    public record Start(String maintenanceType, String description, Instant startedAt, String performedBy) {
    }

    /**
     * {@code POST /nozzle-maintenance/{id}/complete}: finishes an open maintenance log.
     *
     * @param cost            optional non-negative cost ({@code NUMERIC(12,2)}); defaults to {@code 0.00}
     * @param completedAt     optional timestamp; defaults to now
     * @param performedBy     optional technician/vendor name (preserves starting value when omitted)
     * @param notes           optional completion notes
     * @param returnToService whether to return the nozzle to {@code ACTIVE}; defaults to {@code true}
     */
    public record Complete(BigDecimal cost, Instant completedAt, String performedBy, String notes, Boolean returnToService) {
    }

    /**
     * {@code POST /nozzle-maintenance/{id}/cancel}: cancels an {@code IN_PROGRESS} maintenance log.
     *
     * @param reason          why maintenance is cancelled (3–500 characters)
     * @param returnToService whether to return the nozzle to {@code ACTIVE}; defaults to {@code true}
     */
    public record Cancel(String reason, Boolean returnToService) {
    }
}
