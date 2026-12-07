package com.petrolpump.entity;

import com.petrolpump.enums.StockMovementType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * One ledger row ({@code fuel_stock_transactions}): immutable, append-only.
 *
 * @param quantityLitres signed: + into the tank, - out of it
 */
public record StockMovement(long id, long tankId, StockMovementType type, BigDecimal quantityLitres,
                            BigDecimal balanceAfterLitres, String reason, Long createdBy, Instant createdAt) {

    public StockMovement {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(quantityLitres, "quantityLitres");
        Objects.requireNonNull(balanceAfterLitres, "balanceAfterLitres");
    }
}
