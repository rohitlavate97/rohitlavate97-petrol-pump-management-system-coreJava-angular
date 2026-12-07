package com.petrolpump.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * One fuel line dispensed through one nozzle on a {@link Sale} (table {@code sale_items}).
 *
 * <p>{@code unitPrice} snapshots the fuel category's price at transaction time, and
 * {@code lineAmount == (quantityLitres * unitPrice)} rounded {@code HALF_UP} to paise (scale 2).
 */
public record SaleItem(Long id, int lineNumber, long nozzleId, long tankId, long fuelCategoryId,
                       BigDecimal quantityLitres, BigDecimal unitPrice, BigDecimal lineAmount) {

    public static final int QUANTITY_SCALE = FuelTank.LITRE_SCALE;
    public static final int MONEY_SCALE = 2;

    public SaleItem {
        if (lineNumber < 1) {
            throw new IllegalArgumentException("lineNumber must be at least 1");
        }
        quantityLitres = scaledPositive(quantityLitres, QUANTITY_SCALE, "quantityLitres");
        unitPrice = scaledPositive(unitPrice, MONEY_SCALE, "unitPrice");
        lineAmount = scaledPositive(lineAmount, MONEY_SCALE, "lineAmount");
    }

    /** Creates an unsaved sale item computing {@code lineAmount = quantityLitres * unitPrice}. */
    public static SaleItem of(int lineNumber, long nozzleId, long tankId, long fuelCategoryId,
                              BigDecimal quantityLitres, BigDecimal unitPrice) {
        BigDecimal qty = scaledPositive(quantityLitres, QUANTITY_SCALE, "quantityLitres");
        BigDecimal price = scaledPositive(unitPrice, MONEY_SCALE, "unitPrice");
        BigDecimal amount = qty.multiply(price).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("lineAmount must be greater than 0");
        }
        return new SaleItem(null, lineNumber, nozzleId, tankId, fuelCategoryId, qty, price, amount);
    }

    private static BigDecimal scaledPositive(BigDecimal value, int scale, String label) {
        Objects.requireNonNull(value, label);
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(label + " must be greater than 0");
        }
        try {
            return value.setScale(scale, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(label + " must have at most " + scale + " decimal places", e);
        }
    }
}
