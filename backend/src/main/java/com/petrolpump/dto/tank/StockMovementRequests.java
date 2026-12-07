package com.petrolpump.dto.tank;

import java.math.BigDecimal;

/** Request bodies of the stock movement endpoints. */
public final class StockMovementRequests {

    private StockMovementRequests() {
        throw new AssertionError("Holder class");
    }

    /**
     * {@code POST /fuel-tanks/{id}/stock-adjustments}.
     *
     * @param direction      GAIN or LOSS
     * @param quantityLitres positive, up to three decimals; the direction gives the sign
     * @param reason         why the books and the dip disagree (3-255 characters), kept in the ledger
     */
    public record Adjust(String direction, BigDecimal quantityLitres, String reason) {
    }
}
