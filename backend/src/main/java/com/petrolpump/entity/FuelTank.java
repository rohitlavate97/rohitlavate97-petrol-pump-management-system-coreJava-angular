package com.petrolpump.entity;

import com.petrolpump.enums.TankStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;

/**
 * An underground storage tank (table {@code fuel_tanks}).
 *
 * <p>Invariants, mirrored by CHECK constraints: capacity &gt; 0; 0 ≤ stock ≤ capacity;
 * 0 ≤ minimum threshold &lt; capacity. Quantities are litres at scale 3 (millilitres), never rounded.
 *
 * <p>Stock changes go through {@link #applyMovement}, always paired with a ledger row by the
 * service: the ledger ({@code fuel_stock_transactions}) is the source of truth.
 */
public final class FuelTank extends BaseEntity {

    public static final int LITRE_SCALE = 3;

    private String tankNumber;
    private long fuelCategoryId;
    private BigDecimal capacityLitres;
    private BigDecimal currentStockLitres = BigDecimal.ZERO.setScale(LITRE_SCALE);
    private BigDecimal minThresholdLitres;
    private TankStatus status = TankStatus.ACTIVE;

    /** A new, empty tank; opening stock is applied as a movement. */
    public FuelTank(String tankNumber, long fuelCategoryId, BigDecimal capacityLitres, BigDecimal minThresholdLitres) {
        this.tankNumber = normalizeNumber(tankNumber);
        this.fuelCategoryId = fuelCategoryId;
        this.capacityLitres = positive(litres(capacityLitres, "capacity"), "capacity");
        this.minThresholdLitres = threshold(litres(minThresholdLitres, "minimum threshold"), this.capacityLitres);
    }

    public FuelTank(FuelTank source) {
        super(source);
        this.tankNumber = source.tankNumber;
        this.fuelCategoryId = source.fuelCategoryId;
        this.capacityLitres = source.capacityLitres;
        this.currentStockLitres = source.currentStockLitres;
        this.minThresholdLitres = source.minThresholdLitres;
        this.status = source.status;
    }

    public static String normalizeNumber(String tankNumber) {
        if (tankNumber == null || tankNumber.isBlank()) {
            throw new IllegalArgumentException("tank number must not be blank");
        }
        return tankNumber.strip().toUpperCase(Locale.ROOT);
    }

    /** Scale 3 without rounding; more decimals are an error, not a silent change of quantity. */
    public static BigDecimal litres(BigDecimal value, String what) {
        Objects.requireNonNull(value, what);
        try {
            return value.setScale(LITRE_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(what + " must have at most " + LITRE_SCALE + " decimal places", e);
        }
    }

    private static BigDecimal positive(BigDecimal value, String what) {
        if (value.signum() <= 0) {
            throw new IllegalArgumentException(what + " must be positive");
        }
        return value;
    }

    private static BigDecimal threshold(BigDecimal value, BigDecimal capacity) {
        if (value.signum() < 0 || value.compareTo(capacity) >= 0) {
            throw new IllegalArgumentException("minimum threshold must be at least 0 and below the capacity");
        }
        return value;
    }

    /**
     * Adds a signed quantity (+ in, - out) to the stock.
     *
     * @return the new balance
     * @throws IllegalArgumentException if the tank would go below empty or above capacity
     */
    public BigDecimal applyMovement(BigDecimal signedQuantity) {
        BigDecimal balance = currentStockLitres.add(litres(signedQuantity, "quantity"));
        if (balance.signum() < 0) {
            throw new IllegalArgumentException("not enough stock: " + currentStockLitres + " L available");
        }
        if (balance.compareTo(capacityLitres) > 0) {
            throw new IllegalArgumentException("would exceed capacity: " + capacityLitres.subtract(currentStockLitres) + " L of space left");
        }
        currentStockLitres = balance;
        return balance;
    }

    /** @throws IllegalArgumentException if the new capacity is below the current stock or not above the threshold */
    public void changeCapacity(BigDecimal newCapacity) {
        BigDecimal capacity = positive(litres(newCapacity, "capacity"), "capacity");
        if (capacity.compareTo(currentStockLitres) < 0) {
            throw new IllegalArgumentException("capacity can't be below the current stock of " + currentStockLitres + " L");
        }
        threshold(minThresholdLitres, capacity);
        this.capacityLitres = capacity;
    }

    public void changeThreshold(BigDecimal newThreshold) {
        this.minThresholdLitres = threshold(litres(newThreshold, "minimum threshold"), capacityLitres);
    }

    /** @throws IllegalStateException unless the tank is empty: a tank can't hold two fuels */
    public void changeFuelCategory(long newFuelCategoryId) {
        if (newFuelCategoryId != fuelCategoryId && !isEmpty()) {
            throw new IllegalStateException("only an empty tank can change its fuel");
        }
        this.fuelCategoryId = newFuelCategoryId;
    }

    public void changeNumber(String newNumber) {
        this.tankNumber = normalizeNumber(newNumber);
    }

    public void changeStatus(TankStatus newStatus) {
        this.status = Objects.requireNonNull(newStatus, "newStatus");
    }

    /** Below the minimum threshold: time to order fuel. A threshold of 0 never alerts. */
    public boolean isLowStock() {
        return currentStockLitres.compareTo(minThresholdLitres) < 0;
    }

    public boolean isEmpty() {
        return currentStockLitres.signum() == 0;
    }

    public String tankNumber() {
        return tankNumber;
    }

    public long fuelCategoryId() {
        return fuelCategoryId;
    }

    public BigDecimal capacityLitres() {
        return capacityLitres;
    }

    public BigDecimal currentStockLitres() {
        return currentStockLitres;
    }

    public BigDecimal minThresholdLitres() {
        return minThresholdLitres;
    }

    public TankStatus status() {
        return status;
    }

    /** For {@link FuelTankRestorer}: stored stock is trusted as is (the ledger already holds it). */
    void restoreStock(BigDecimal stock) {
        this.currentStockLitres = litres(stock, "stock");
    }
}
