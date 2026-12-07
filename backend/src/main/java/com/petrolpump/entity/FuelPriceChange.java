package com.petrolpump.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * One row of {@code fuel_price_history}: immutable, append-only.
 *
 * @param oldPrice        {@code null} for the price set when the category was created
 * @param changedByUserId {@code null} when set by the system
 */
public record FuelPriceChange(long id, long fuelCategoryId, BigDecimal oldPrice, BigDecimal newPrice,
                              Instant effectiveFrom, Long changedByUserId, String reason) {

    public FuelPriceChange {
        Objects.requireNonNull(newPrice, "newPrice");
        Objects.requireNonNull(effectiveFrom, "effectiveFrom");
        Objects.requireNonNull(reason, "reason");
    }

    public boolean isInitialPrice() {
        return oldPrice == null;
    }
}
