package com.petrolpump.mapper;

import com.petrolpump.dto.nozzle.NozzleResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;

/** A nozzle with its dispenser, tank and fuel to an API response. */
public final class NozzleMapper {

    private NozzleMapper() {
        throw new AssertionError("Utility class");
    }

    public static String label(String dispenserCode, int nozzleNumber) {
        return dispenserCode + "-N" + nozzleNumber;
    }

    /** Selling needs all three in service: the nozzle, its dispenser and its tank. */
    public static boolean canDispense(FuelNozzle nozzle, Dispenser dispenser, FuelTank tank) {
        return nozzle.status().canDispense() && dispenser.canDispense() && tank.status().canDispense();
    }

    public static NozzleResponse toResponse(FuelNozzle nozzle, Dispenser dispenser, FuelTank tank, FuelCategory fuel) {
        return new NozzleResponse(nozzle.id(), label(dispenser.code(), nozzle.nozzleNumber()), nozzle.dispenserId(), dispenser.code(),
                nozzle.nozzleNumber(), nozzle.tankId(), tank.tankNumber(), tank.fuelCategoryId(),
                fuel == null ? null : fuel.code(), fuel == null ? null : fuel.name(),
                nozzle.openingMeterReading(), nozzle.currentMeterReading(), nozzle.status().name(),
                canDispense(nozzle, dispenser, tank), nozzle.createdAt(), nozzle.updatedAt());
    }
}
