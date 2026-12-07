package com.petrolpump.entity;

import com.petrolpump.enums.NozzleStatus;

import java.math.BigDecimal;
import java.time.Instant;

/** Rebuilds stored nozzles for row mappers. */
public final class FuelNozzleRestorer {

    private FuelNozzleRestorer() {
        throw new AssertionError("Utility class");
    }

    public static FuelNozzle restore(long id, long dispenserId, int nozzleNumber, long tankId, BigDecimal openingMeterReading,
                                     BigDecimal currentMeterReading, NozzleStatus status, Instant createdAt, Instant updatedAt) {
        FuelNozzle nozzle = new FuelNozzle(dispenserId, nozzleNumber, tankId, openingMeterReading);
        nozzle.restoreCurrentMeterReading(currentMeterReading);
        nozzle.changeStatus(status);
        nozzle.assignId(id);
        nozzle.markCreated(createdAt);
        nozzle.markUpdated(updatedAt);
        return nozzle;
    }
}
