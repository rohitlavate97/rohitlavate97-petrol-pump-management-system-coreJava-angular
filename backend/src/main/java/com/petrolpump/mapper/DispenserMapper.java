package com.petrolpump.mapper;

import com.petrolpump.dto.dispenser.DispenserResponse;
import com.petrolpump.entity.Dispenser;

/** Dispenser entity to API response. */
public final class DispenserMapper {

    private DispenserMapper() {
        throw new AssertionError("Utility class");
    }

    public static DispenserResponse toResponse(Dispenser dispenser) {
        return new DispenserResponse(dispenser.id(), dispenser.code(), dispenser.name(), dispenser.make(), dispenser.serialNumber(),
                dispenser.installedOn(), dispenser.status().name(), dispenser.canDispense(), dispenser.createdAt(),
                dispenser.updatedAt());
    }
}
