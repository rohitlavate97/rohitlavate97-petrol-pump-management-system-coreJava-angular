package com.petrolpump.dto.tank;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;

/**
 * A tank below its minimum threshold, with the numbers needed to order fuel.
 *
 * @param shortfallLitres         threshold - stock: the least to order to clear the alert
 * @param refillableLitres        capacity - stock: the most the tank can take
 * @param percentOfThreshold      stock as a percentage of the threshold, one decimal (the ranking key)
 */
@JsonPropertyOrder({"id", "tankNumber", "fuelCategoryId", "fuelCategoryCode", "fuelCategoryName", "currentStockLitres",
        "minThresholdLitres", "capacityLitres", "shortfallLitres", "refillableLitres", "percentOfThreshold", "fillPercent"})
public record LowStockTankResponse(long id, String tankNumber, long fuelCategoryId, String fuelCategoryCode, String fuelCategoryName,
                                   BigDecimal currentStockLitres, BigDecimal minThresholdLitres, BigDecimal capacityLitres,
                                   BigDecimal shortfallLitres, BigDecimal refillableLitres, BigDecimal percentOfThreshold,
                                   BigDecimal fillPercent) {
}
