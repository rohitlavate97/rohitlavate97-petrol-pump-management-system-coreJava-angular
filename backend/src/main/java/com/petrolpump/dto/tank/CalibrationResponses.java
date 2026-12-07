package com.petrolpump.dto.tank;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.util.List;

/** Response bodies of the calibration endpoints. */
public final class CalibrationResponses {

    private CalibrationResponses() {
        throw new AssertionError("Holder class");
    }

    @JsonPropertyOrder({"dipMm", "volumeLitres"})
    public record Point(BigDecimal dipMm, BigDecimal volumeLitres) {
    }

    /** A tank's chart; {@code points} is empty (and the maxima null) when the tank has none yet. */
    @JsonPropertyOrder({"tankId", "tankNumber", "capacityLitres", "points", "maxDipMm", "maxVolumeLitres"})
    public record Chart(long tankId, String tankNumber, BigDecimal capacityLitres, List<Point> points,
                        BigDecimal maxDipMm, BigDecimal maxVolumeLitres) {

        public Chart {
            points = List.copyOf(points);
        }
    }

    /** A dip reading converted to litres; {@code interpolated} is false for an exact chart row. */
    @JsonPropertyOrder({"tankId", "dipMm", "volumeLitres", "interpolated"})
    public record Volume(long tankId, BigDecimal dipMm, BigDecimal volumeLitres, boolean interpolated) {
    }
}
