package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockMovementTypeTest {

    private static final BigDecimal IN = new BigDecimal("12.500");
    private static final BigDecimal OUT = new BigDecimal("-12.500");
    private static final BigDecimal NONE = new BigDecimal("0.000");

    @Test
    @DisplayName("each type fixes the sign of its quantity, like fuel_stock_transactions_sign_check")
    void signRules() {
        assertTrue(StockMovementType.OPENING.allowsSignOf(IN));
        assertTrue(StockMovementType.OPENING.allowsSignOf(NONE), "an empty tank opens with 0 L");
        assertFalse(StockMovementType.OPENING.allowsSignOf(OUT));

        assertTrue(StockMovementType.PURCHASE.allowsSignOf(IN));
        assertFalse(StockMovementType.PURCHASE.allowsSignOf(NONE));
        assertFalse(StockMovementType.PURCHASE.allowsSignOf(OUT));

        assertTrue(StockMovementType.SALE.allowsSignOf(OUT));
        assertFalse(StockMovementType.SALE.allowsSignOf(NONE));
        assertFalse(StockMovementType.SALE.allowsSignOf(IN));

        assertTrue(StockMovementType.SALE_REVERSAL.allowsSignOf(IN));
        assertFalse(StockMovementType.SALE_REVERSAL.allowsSignOf(NONE));
        assertFalse(StockMovementType.SALE_REVERSAL.allowsSignOf(OUT));

        assertTrue(StockMovementType.ADJUSTMENT_GAIN.allowsSignOf(IN));
        assertFalse(StockMovementType.ADJUSTMENT_GAIN.allowsSignOf(NONE));
        assertFalse(StockMovementType.ADJUSTMENT_GAIN.allowsSignOf(OUT));

        assertTrue(StockMovementType.ADJUSTMENT_LOSS.allowsSignOf(OUT));
        assertFalse(StockMovementType.ADJUSTMENT_LOSS.allowsSignOf(NONE));
        assertFalse(StockMovementType.ADJUSTMENT_LOSS.allowsSignOf(IN));
    }

    @Test
    @DisplayName("only gains and losses are adjustments")
    void adjustments() {
        assertFalse(StockMovementType.OPENING.isAdjustment());
        assertFalse(StockMovementType.PURCHASE.isAdjustment());
        assertFalse(StockMovementType.SALE.isAdjustment());
        assertFalse(StockMovementType.SALE_REVERSAL.isAdjustment());
        assertTrue(StockMovementType.ADJUSTMENT_GAIN.isAdjustment());
        assertTrue(StockMovementType.ADJUSTMENT_LOSS.isAdjustment());
    }
}
