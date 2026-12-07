package com.petrolpump.dto.tank;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A tank with its stock picture.
 *
 * @param fillPercent stock as a percentage of capacity, one decimal (display only)
 * @param lowStock    stock is below the minimum threshold
 */
@JsonPropertyOrder({"id", "tankNumber", "fuelCategoryId", "fuelCategoryCode", "fuelCategoryName", "capacityLitres",
        "currentStockLitres", "minThresholdLitres", "fillPercent", "lowStock", "status", "createdAt", "updatedAt"})
public record FuelTankResponse(long id, String tankNumber, long fuelCategoryId, String fuelCategoryCode, String fuelCategoryName,
                               BigDecimal capacityLitres, BigDecimal currentStockLitres, BigDecimal minThresholdLitres,
                               BigDecimal fillPercent, boolean lowStock, String status, Instant createdAt, Instant updatedAt) {
}
