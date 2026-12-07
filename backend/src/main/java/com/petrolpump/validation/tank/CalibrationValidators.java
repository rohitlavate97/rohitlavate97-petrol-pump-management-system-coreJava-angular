package com.petrolpump.validation.tank;

import com.petrolpump.dto.tank.CalibrationRequests;
import com.petrolpump.entity.CalibrationChart;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.math.BigDecimal;

/**
 * Shape checks per point (reported as {@code points[3].dipMm}); the chart-level rules - strictly
 * increasing, within capacity - are checked by the service on the whole chart.
 */
public final class CalibrationValidators {

    private static final BigDecimal MAX_DIP_MM = new BigDecimal("100000");
    private static final BigDecimal MAX_LITRES = new BigDecimal("1000000");

    private static final Validator<CalibrationRequests.Point> POINT = Validator.forType(CalibrationRequests.Point.class)
            .field("dipMm", CalibrationRequests.Point::dipMm, Rules.notNull(),
                    Rules.<BigDecimal>positiveOrZero().and(Rules.maxDecimalPlaces(1)).and(Rules.max(MAX_DIP_MM)))
            .field("volumeLitres", CalibrationRequests.Point::volumeLitres, Rules.notNull(),
                    Rules.<BigDecimal>positiveOrZero().and(Rules.maxDecimalPlaces(3)).and(Rules.max(MAX_LITRES)))
            .build();

    public static final Validator<CalibrationRequests.Replace> REPLACE = Validator.forType(CalibrationRequests.Replace.class)
            .field("points", CalibrationRequests.Replace::points, Rules.notNull(), Rules.maxSize(CalibrationChart.MAX_POINTS))
            .each("points", CalibrationRequests.Replace::points, POINT)
            .build();

    private CalibrationValidators() {
        throw new AssertionError("Utility class");
    }
}
