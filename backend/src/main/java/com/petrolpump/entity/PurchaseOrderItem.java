package com.petrolpump.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * One fuel line on a {@link PurchaseOrder} (table {@code purchase_order_items}).
 *
 * <p>Quantities keep 3 decimal places (millilitres), prices and tax rates keep 2 decimal places,
 * and {@code lineTotal == taxableAmount + taxAmount} is invariant.
 */
public record PurchaseOrderItem(Long id, int lineNumber, long fuelCategoryId, BigDecimal quantityLitres,
                                BigDecimal unitPrice, BigDecimal taxRate, BigDecimal taxableAmount,
                                BigDecimal taxAmount, BigDecimal lineTotal) {

    public static final int QUANTITY_SCALE = FuelTank.LITRE_SCALE;
    public static final int MONEY_SCALE = 2;
    public static final BigDecimal MAX_TAX_RATE = new BigDecimal("100.00");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    public PurchaseOrderItem {
        if (lineNumber < 1) {
            throw new IllegalArgumentException("lineNumber must be at least 1");
        }
        quantityLitres = scaledPositive(quantityLitres, QUANTITY_SCALE, "quantityLitres");
        unitPrice = scaledPositive(unitPrice, MONEY_SCALE, "unitPrice");
        taxRate = scaledNonNegative(taxRate == null ? BigDecimal.ZERO : taxRate, MONEY_SCALE, "taxRate");
        if (taxRate.compareTo(MAX_TAX_RATE) > 0) {
            throw new IllegalArgumentException("taxRate must not exceed " + MAX_TAX_RATE);
        }
        taxableAmount = scaledPositive(taxableAmount, MONEY_SCALE, "taxableAmount");
        taxAmount = scaledNonNegative(taxAmount, MONEY_SCALE, "taxAmount");
        lineTotal = scaledPositive(lineTotal, MONEY_SCALE, "lineTotal");
        if (lineTotal.compareTo(taxableAmount.add(taxAmount)) != 0) {
            throw new IllegalArgumentException("lineTotal must equal taxableAmount + taxAmount");
        }
    }

    /** Builds a line item and computes exact taxable, tax and line-total amounts. */
    public static PurchaseOrderItem of(int lineNumber, long fuelCategoryId, BigDecimal quantityLitres,
                                       BigDecimal unitPrice, BigDecimal taxRate) {
        BigDecimal qty = scaledPositive(quantityLitres, QUANTITY_SCALE, "quantityLitres");
        BigDecimal price = scaledPositive(unitPrice, MONEY_SCALE, "unitPrice");
        BigDecimal rate = scaledNonNegative(taxRate == null ? BigDecimal.ZERO : taxRate, MONEY_SCALE, "taxRate");
        if (rate.compareTo(MAX_TAX_RATE) > 0) {
            throw new IllegalArgumentException("taxRate must not exceed " + MAX_TAX_RATE);
        }
        BigDecimal taxable = qty.multiply(price).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        if (taxable.signum() <= 0) {
            throw new IllegalArgumentException("taxableAmount must be greater than 0");
        }
        BigDecimal tax = taxable.multiply(rate).divide(ONE_HUNDRED, MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal total = taxable.add(tax);
        return new PurchaseOrderItem(null, lineNumber, fuelCategoryId, qty, price, rate, taxable, tax, total);
    }

    private static BigDecimal scaledPositive(BigDecimal value, int scale, String label) {
        BigDecimal scaled = scaledNonNegative(value, scale, label);
        if (scaled.signum() <= 0) {
            throw new IllegalArgumentException(label + " must be greater than 0");
        }
        return scaled;
    }

    private static BigDecimal scaledNonNegative(BigDecimal value, int scale, String label) {
        Objects.requireNonNull(value, label);
        if (value.signum() < 0) {
            throw new IllegalArgumentException(label + " must not be negative");
        }
        try {
            return value.setScale(scale, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(label + " must have at most " + scale + " decimal places", e);
        }
    }
}
