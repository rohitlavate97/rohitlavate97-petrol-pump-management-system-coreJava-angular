package com.petrolpump.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A tank's dip-to-volume chart: an immutable, always-valid value object.
 *
 * <h2>Why a {@link TreeMap}</h2>
 * Converting a dip that falls between two chart rows needs the nearest rows below and above it.
 * A sorted map answers both in O(log n) with {@link NavigableMap#floorEntry} and
 * {@link NavigableMap#ceilingEntry}. It also compares {@code BigDecimal} keys with
 * {@code compareTo}, so {@code 100} and {@code 100.0} are the <em>same</em> dip - a {@code HashMap}
 * would keep both, because {@code BigDecimal.equals} also compares scale.
 *
 * <h2>Rules</h2>
 * 2 to {@value #MAX_POINTS} points, no duplicate dips, and volumes strictly increasing with the dip
 * (a deeper reading always means more fuel). Points may arrive in any order.
 */
public final class CalibrationChart {

    public static final int MIN_POINTS = 2;
    public static final int MAX_POINTS = 2000;

    /** A converted reading; {@code interpolated} is false when the dip is exactly a chart row. */
    public record Conversion(BigDecimal dipMm, BigDecimal volumeLitres, boolean interpolated) {
    }

    private final NavigableMap<BigDecimal, BigDecimal> volumeByDip;

    /** @throws IllegalArgumentException describing the first rule broken */
    public CalibrationChart(List<CalibrationPoint> points) {
        Objects.requireNonNull(points, "points");
        if (points.size() < MIN_POINTS || points.size() > MAX_POINTS) {
            throw new IllegalArgumentException("a chart needs between " + MIN_POINTS + " and " + MAX_POINTS + " points");
        }
        TreeMap<BigDecimal, BigDecimal> map = new TreeMap<>();
        for (CalibrationPoint point : points) {
            if (map.put(point.dipMm(), point.volumeLitres()) != null) {
                throw new IllegalArgumentException("dip " + point.dipMm() + " mm appears more than once");
            }
        }
        BigDecimal previous = null;
        for (Map.Entry<BigDecimal, BigDecimal> entry : map.entrySet()) {
            if (previous != null && entry.getValue().compareTo(previous) <= 0) {
                throw new IllegalArgumentException("volume must increase with the dip; at " + entry.getKey() + " mm it is "
                        + entry.getValue() + " L, not more than " + previous + " L");
            }
            previous = entry.getValue();
        }
        this.volumeByDip = Collections.unmodifiableNavigableMap(map);
    }

    /**
     * Volume at a dip, interpolated linearly between the surrounding rows and rounded to
     * millilitres (the chart itself is an approximation of the tank's geometry).
     *
     * @throws IllegalArgumentException if the dip lies outside the chart: no extrapolation
     */
    public Conversion volumeAt(BigDecimal dipMm) {
        Objects.requireNonNull(dipMm, "dipMm");
        BigDecimal exact = volumeByDip.get(dipMm);
        if (exact != null) {
            return new Conversion(dipMm, exact, false);
        }
        Map.Entry<BigDecimal, BigDecimal> below = volumeByDip.floorEntry(dipMm);
        Map.Entry<BigDecimal, BigDecimal> above = volumeByDip.ceilingEntry(dipMm);
        if (below == null || above == null) {
            throw new IllegalArgumentException("dip " + dipMm + " mm is outside the chart (" + volumeByDip.firstKey()
                    + " to " + volumeByDip.lastKey() + " mm)");
        }
        // v = v0 + (d - d0) * (v1 - v0) / (d1 - d0); the only rounding is the final division.
        BigDecimal fraction = dipMm.subtract(below.getKey()).multiply(above.getValue().subtract(below.getValue()));
        BigDecimal volume = below.getValue().add(
                fraction.divide(above.getKey().subtract(below.getKey()), FuelTank.LITRE_SCALE, RoundingMode.HALF_UP));
        return new Conversion(dipMm, volume, true);
    }

    public List<CalibrationPoint> points() {
        List<CalibrationPoint> points = new ArrayList<>(volumeByDip.size());
        volumeByDip.forEach((dip, volume) -> points.add(new CalibrationPoint(dip, volume)));
        return List.copyOf(points);
    }

    public BigDecimal maxDipMm() {
        return volumeByDip.lastKey();
    }

    public BigDecimal maxVolumeLitres() {
        return volumeByDip.lastEntry().getValue();
    }
}
