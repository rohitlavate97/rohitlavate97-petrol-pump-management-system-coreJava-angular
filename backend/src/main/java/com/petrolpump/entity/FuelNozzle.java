package com.petrolpump.entity;

import com.petrolpump.enums.NozzleStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * A nozzle on a dispenser, drawing from one tank (table {@code fuel_nozzles}). Its fuel is the
 * tank's fuel. The totalizer ({@code currentMeterReading}) starts at the opening reading and only
 * moves forward (meter readings, Phase 11C).
 */
public final class FuelNozzle extends BaseEntity {

    public static final int MIN_NUMBER = 1;
    public static final int MAX_NUMBER = 99;
    public static final int METER_SCALE = 3;
    /** NUMERIC(14,3): eleven digits before the point. */
    public static final BigDecimal MAX_METER_READING = new BigDecimal("99999999999.999");

    private final long dispenserId;
    private int nozzleNumber;
    private long tankId;
    private final BigDecimal openingMeterReading;
    private BigDecimal currentMeterReading;
    private NozzleStatus status = NozzleStatus.ACTIVE;

    public FuelNozzle(long dispenserId, int nozzleNumber, long tankId, BigDecimal openingMeterReading) {
        this.dispenserId = dispenserId;
        this.nozzleNumber = checkedNumber(nozzleNumber);
        this.tankId = tankId;
        this.openingMeterReading = meterReading(openingMeterReading == null ? BigDecimal.ZERO : openingMeterReading, "opening meter reading");
        this.currentMeterReading = this.openingMeterReading;
    }

    public FuelNozzle(FuelNozzle source) {
        super(source);
        this.dispenserId = source.dispenserId;
        this.nozzleNumber = source.nozzleNumber;
        this.tankId = source.tankId;
        this.openingMeterReading = source.openingMeterReading;
        this.currentMeterReading = source.currentMeterReading;
        this.status = source.status;
    }

    /** Exactly {@link #METER_SCALE} decimals, never rounded; non-negative and within the column. */
    public static BigDecimal meterReading(BigDecimal value, String label) {
        Objects.requireNonNull(value, label);
        if (value.signum() < 0 || value.compareTo(MAX_METER_READING) > 0) {
            throw new IllegalArgumentException(label + " must be between 0 and " + MAX_METER_READING);
        }
        try {
            return value.setScale(METER_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(label + " must have at most " + METER_SCALE + " decimals", e);
        }
    }

    private static int checkedNumber(int nozzleNumber) {
        if (nozzleNumber < MIN_NUMBER || nozzleNumber > MAX_NUMBER) {
            throw new IllegalArgumentException("nozzle number must be between " + MIN_NUMBER + " and " + MAX_NUMBER);
        }
        return nozzleNumber;
    }

    public void renumber(int newNumber) {
        this.nozzleNumber = checkedNumber(newNumber);
    }

    /**
     * Re-plumbs the nozzle to another tank.
     *
     * @throws IllegalStateException while the nozzle can sell - take it out of service first
     */
    public void connectTo(long newTankId) {
        if (newTankId != tankId && !status.allowsTankChange()) {
            throw new IllegalStateException("an " + status + " nozzle can't be moved to another tank");
        }
        this.tankId = newTankId;
    }

    public void changeStatus(NozzleStatus newStatus) {
        this.status = Objects.requireNonNull(newStatus, "newStatus");
    }

    /**
     * Moves the totalizer forward to a recorded reading (opening or closing a shift).
     *
     * @throws IllegalArgumentException if the reading is behind the current one
     */
    public void advanceMeterTo(BigDecimal reading) {
        BigDecimal checked = meterReading(reading, "meter reading");
        if (checked.compareTo(currentMeterReading) < 0) {
            throw new IllegalArgumentException("meter reading " + checked + " is behind the current " + currentMeterReading);
        }
        this.currentMeterReading = checked;
    }

    /**
     * Sets the totalizer after a manager corrected the latest reading; it may move back, but never
     * below the reading the nozzle was fitted with.
     */
    public void correctMeterTo(BigDecimal reading) {
        restoreCurrentMeterReading(reading);
    }

    /** Used by the restorer only: the stored reading may be ahead of the opening one. */
    void restoreCurrentMeterReading(BigDecimal reading) {
        BigDecimal checked = meterReading(reading, "current meter reading");
        if (checked.compareTo(openingMeterReading) < 0) {
            throw new IllegalArgumentException("current meter reading can't be below the opening reading");
        }
        this.currentMeterReading = checked;
    }

    public long dispenserId() {
        return dispenserId;
    }

    public int nozzleNumber() {
        return nozzleNumber;
    }

    public long tankId() {
        return tankId;
    }

    public BigDecimal openingMeterReading() {
        return openingMeterReading;
    }

    public BigDecimal currentMeterReading() {
        return currentMeterReading;
    }

    public NozzleStatus status() {
        return status;
    }
}
