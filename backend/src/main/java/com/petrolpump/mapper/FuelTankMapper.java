package com.petrolpump.mapper;

import com.petrolpump.dto.tank.FuelTankResponse;
import com.petrolpump.dto.tank.LowStockTankResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelTank;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class FuelTankMapper {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private FuelTankMapper() {
        throw new AssertionError("Utility class");
    }

    /** @param category the tank's fuel category, or {@code null} if it can't be resolved */
    public static FuelTankResponse toResponse(FuelTank tank, FuelCategory category) {
        return new FuelTankResponse(tank.id(), tank.tankNumber(), tank.fuelCategoryId(),
                category == null ? null : category.code(), category == null ? null : category.name(),
                tank.capacityLitres(), tank.currentStockLitres(), tank.minThresholdLitres(), fillPercent(tank),
                tank.isLowStock(), tank.status().name(), tank.createdAt(), tank.updatedAt());
    }

    public static LowStockTankResponse toLowStockResponse(FuelTank tank, FuelCategory category) {
        return new LowStockTankResponse(tank.id(), tank.tankNumber(), tank.fuelCategoryId(),
                category == null ? null : category.code(), category == null ? null : category.name(),
                tank.currentStockLitres(), tank.minThresholdLitres(), tank.capacityLitres(),
                tank.minThresholdLitres().subtract(tank.currentStockLitres()), tank.capacityLitres().subtract(tank.currentStockLitres()),
                tank.currentStockLitres().multiply(HUNDRED).divide(tank.minThresholdLitres(), 1, RoundingMode.HALF_UP),
                fillPercent(tank));
    }

    /** Division needs an explicit scale and rounding: 1/3 has no exact decimal form (ArithmeticException otherwise). */
    static BigDecimal fillPercent(FuelTank tank) {
        return tank.currentStockLitres().multiply(HUNDRED).divide(tank.capacityLitres(), 1, RoundingMode.HALF_UP);
    }
}
