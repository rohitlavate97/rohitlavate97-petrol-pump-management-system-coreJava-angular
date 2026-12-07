package com.petrolpump.entity;

import com.petrolpump.enums.DispenserStatus;

import java.time.Instant;
import java.time.LocalDate;

/** Rebuilds stored dispensers for row mappers. */
public final class DispenserRestorer {

    private DispenserRestorer() {
        throw new AssertionError("Utility class");
    }

    public static Dispenser restore(long id, String code, String name, String make, String serialNumber, LocalDate installedOn,
                                    DispenserStatus status, Instant createdAt, Instant updatedAt) {
        Dispenser dispenser = new Dispenser(code, name, make, serialNumber, installedOn);
        dispenser.assignId(id);
        dispenser.markCreated(createdAt);
        dispenser.markUpdated(updatedAt);
        dispenser.changeStatus(status);
        return dispenser;
    }
}
