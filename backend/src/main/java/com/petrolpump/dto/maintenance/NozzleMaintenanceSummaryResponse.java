package com.petrolpump.dto.maintenance;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Duration;

/** Aggregated maintenance durations and costs for one nozzle. */
@JsonPropertyOrder({"nozzleId", "nozzleLabel", "completedCount", "inProgressCount", "cancelledCount", "totalDuration",
        "totalDurationMinutes", "totalCost"})
public record NozzleMaintenanceSummaryResponse(long nozzleId, String nozzleLabel, long completedCount, long inProgressCount,
                                               long cancelledCount, Duration totalDuration, long totalDurationMinutes,
                                               BigDecimal totalCost) {
}
