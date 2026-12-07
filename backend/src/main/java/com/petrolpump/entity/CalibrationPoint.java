package com.petrolpump.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * One chart row: at this dip (mm), the tank holds this volume (litres).
 * Dips have one decimal, volumes three; neither is ever rounded on input.
 */
public record CalibrationPoint(BigDecimal dipMm, BigDecimal volumeLitres) {

    public static final int DIP_SCALE = 1;

    public CalibrationPoint {
        dipMm = scaled(dipMm, DIP_SCALE, "dip");
        volumeLitres = scaled(volumeLitres, FuelTank.LITRE_SCALE, "volume");
    }

    static BigDecimal scaled(BigDecimal value, int scale, String what) {
        Objects.requireNonNull(value, what);
        if (value.signum() < 0) {
            throw new IllegalArgumentException(what + " must not be negative");
        }
        try {
            return value.setScale(scale, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException(what + " must have at most " + scale + " decimal place(s)", e);
        }
    }
}
