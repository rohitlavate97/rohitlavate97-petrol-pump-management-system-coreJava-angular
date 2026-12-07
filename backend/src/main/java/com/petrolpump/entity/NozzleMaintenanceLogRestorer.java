package com.petrolpump.entity;

import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;

import java.math.BigDecimal;
import java.time.Instant;

/** Rebuilds stored nozzle maintenance logs for row mappers. */
public final class NozzleMaintenanceLogRestorer {

    private NozzleMaintenanceLogRestorer() {
        throw new AssertionError("Utility class");
    }

    public static NozzleMaintenanceLog restore(long id, long nozzleId, MaintenanceType maintenanceType, String description,
                                               MaintenanceStatus status, Instant startedAt, Instant completedAt,
                                               Instant cancelledAt, BigDecimal cost, String performedBy, String notes,
                                               long startedBy, Long completedBy, Long cancelledBy,
                                               Instant createdAt, Instant updatedAt) {
        NozzleMaintenanceLog log = new NozzleMaintenanceLog(nozzleId, maintenanceType, description, startedAt, performedBy,
                startedBy);
        log.restoreState(status, completedAt, cancelledAt, cost, notes, completedBy, cancelledBy);
        log.assignId(id);
        log.markCreated(createdAt);
        log.markUpdated(updatedAt);
        return log;
    }
}
