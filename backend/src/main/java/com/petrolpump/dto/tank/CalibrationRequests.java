package com.petrolpump.dto.tank;

import java.math.BigDecimal;
import java.util.List;

/** Request bodies of the calibration endpoints. */
public final class CalibrationRequests {

    private CalibrationRequests() {
        throw new AssertionError("Holder class");
    }

    /** One chart row: dip in millimetres (1 decimal), volume in litres (3 decimals). */
    public record Point(BigDecimal dipMm, BigDecimal volumeLitres) {
    }

    /** {@code PUT /fuel-tanks/{id}/calibration}: the complete new chart, in any order. */
    public record Replace(List<Point> points) {
    }
}
