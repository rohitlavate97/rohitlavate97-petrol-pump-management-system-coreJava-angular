package com.petrolpump.mapper;

import com.petrolpump.dto.tank.StockMovementResponse;
import com.petrolpump.entity.StockMovement;

/** Ledger rows to API responses. */
public final class StockMovementMapper {

    private StockMovementMapper() {
        throw new AssertionError("Utility class");
    }

    public static StockMovementResponse toResponse(StockMovement movement) {
        return new StockMovementResponse(movement.id(), movement.tankId(), movement.type().name(), movement.quantityLitres(),
                movement.balanceAfterLitres(), movement.reason(), movement.referenceType(), movement.referenceId(),
                movement.createdBy(), movement.createdAt());
    }
}
