package com.petrolpump.entity;

import com.petrolpump.enums.StockMovementType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * One ledger row ({@code fuel_stock_transactions}): immutable, append-only.
 *
 * @param quantityLitres signed: + into the tank, - out of it
 * @param referenceType  optional source entity type (e.g. {@code FUEL_PURCHASE}, {@code SALE})
 * @param referenceId    optional source entity id, always paired with {@code referenceType}
 */
public record StockMovement(long id, long tankId, StockMovementType type, BigDecimal quantityLitres,
                            BigDecimal balanceAfterLitres, String reason, String referenceType, Long referenceId,
                            Long createdBy, Instant createdAt) {

    public StockMovement {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(quantityLitres, "quantityLitres");
        Objects.requireNonNull(balanceAfterLitres, "balanceAfterLitres");
        if ((referenceType == null) != (referenceId == null)) {
            throw new IllegalArgumentException("referenceType and referenceId must both be set or both null");
        }
    }

    public StockMovement(long id, long tankId, StockMovementType type, BigDecimal quantityLitres,
                         BigDecimal balanceAfterLitres, String reason, Long createdBy, Instant createdAt) {
        this(id, tankId, type, quantityLitres, balanceAfterLitres, reason, null, null, createdBy, createdAt);
    }
}
