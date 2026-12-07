package com.petrolpump.dto.tank;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** The ledger row an adjustment wrote and the tank as it is afterwards. */
@JsonPropertyOrder({"movement", "tank"})
public record StockAdjustmentResponse(StockMovementResponse movement, FuelTankResponse tank) {
}
