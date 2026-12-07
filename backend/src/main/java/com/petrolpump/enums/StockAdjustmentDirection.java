package com.petrolpump.enums;

import java.math.BigDecimal;

/** Which way a manual stock adjustment goes; the request names a direction and a positive quantity. */
public enum StockAdjustmentDirection {
    /** More fuel measured than the books show. */
    GAIN(StockMovementType.ADJUSTMENT_GAIN),
    /** Less fuel measured than the books show. */
    LOSS(StockMovementType.ADJUSTMENT_LOSS);

    private final StockMovementType movementType;

    StockAdjustmentDirection(StockMovementType movementType) {
        this.movementType = movementType;
    }

    public StockMovementType movementType() {
        return movementType;
    }

    /** The ledger's signed quantity: + for a gain, - for a loss. */
    public BigDecimal signed(BigDecimal quantity) {
        return this == GAIN ? quantity : quantity.negate();
    }
}
