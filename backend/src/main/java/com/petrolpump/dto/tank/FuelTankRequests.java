package com.petrolpump.dto.tank;

import java.math.BigDecimal;

/** Request bodies of the fuel tank endpoints. Quantities are litres with up to three decimals. */
public final class FuelTankRequests {

    private FuelTankRequests() {
        throw new AssertionError("Holder class");
    }

    /** {@code POST /fuel-tanks}; {@code openingStockLitres} defaults to 0 and is recorded in the ledger. */
    public record Create(String tankNumber, Long fuelCategoryId, BigDecimal capacityLitres, BigDecimal minThresholdLitres,
                         BigDecimal openingStockLitres) {
    }

    /** {@code PUT /fuel-tanks/{id}}; the fuel category can only change while the tank is empty. */
    public record Update(String tankNumber, Long fuelCategoryId, BigDecimal capacityLitres, BigDecimal minThresholdLitres) {
    }

    /** {@code PATCH /fuel-tanks/{id}/status}: ACTIVE, MAINTENANCE or INACTIVE. */
    public record ChangeStatus(String status) {
    }
}
