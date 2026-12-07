package com.petrolpump.repository.maintenance;

import com.petrolpump.entity.NozzleMaintenanceLog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Objects;

/**
 * Aggregated maintenance counts, duration and cost for one nozzle over a queried window.
 * Only {@code COMPLETED} logs contribute to {@code totalDuration} and {@code totalCost}.
 */
public record NozzleMaintenanceSummary(long nozzleId, long completedCount, long inProgressCount, long cancelledCount,
                                       Duration totalDuration, BigDecimal totalCost) {

    public NozzleMaintenanceSummary {
        totalDuration = Objects.requireNonNullElse(totalDuration, Duration.ZERO);
        totalCost = Objects.requireNonNullElse(totalCost, BigDecimal.ZERO)
                .setScale(NozzleMaintenanceLog.COST_SCALE, RoundingMode.UNNECESSARY);
    }
}
