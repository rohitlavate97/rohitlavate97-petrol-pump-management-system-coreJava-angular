package com.petrolpump.dto.maintenance;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/**
 * One nozzle maintenance log.
 *
 * @param duration        elapsed work time when {@code COMPLETED}, {@code null} otherwise
 * @param durationMinutes whole minutes of {@code duration}, {@code null} when not completed
 */
@JsonPropertyOrder({"id", "nozzleId", "nozzleLabel", "maintenanceType", "description", "status", "startedAt", "completedAt",
        "cancelledAt", "duration", "durationMinutes", "cost", "performedBy", "notes", "startedBy", "completedBy",
        "cancelledBy", "createdAt", "updatedAt"})
public record NozzleMaintenanceResponse(long id, long nozzleId, String nozzleLabel, String maintenanceType, String description,
                                        String status, Instant startedAt, Instant completedAt, Instant cancelledAt,
                                        Duration duration, Long durationMinutes, BigDecimal cost, String performedBy, String notes,
                                        long startedBy, Long completedBy, Long cancelledBy, Instant createdAt, Instant updatedAt) {
}
