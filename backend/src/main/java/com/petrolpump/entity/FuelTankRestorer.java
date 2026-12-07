package com.petrolpump.entity;

import com.petrolpump.enums.TankStatus;

import java.math.BigDecimal;
import java.time.Instant;

/** Rebuilds stored tanks for row mappers. */
public final class FuelTankRestorer {

    private FuelTankRestorer() {
        throw new AssertionError("Utility class");
    }

    public static FuelTank restore(long id, String tankNumber, long fuelCategoryId, BigDecimal capacity, BigDecimal stock,
                                   BigDecimal minThreshold, TankStatus status, Instant createdAt, Instant updatedAt) {
        FuelTank tank = new FuelTank(tankNumber, fuelCategoryId, capacity, minThreshold);
        tank.assignId(id);
        tank.markCreated(createdAt);
        tank.markUpdated(updatedAt);
        tank.restoreStock(stock);
        tank.changeStatus(status);
        return tank;
    }
}
