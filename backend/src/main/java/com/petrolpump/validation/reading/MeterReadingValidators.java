package com.petrolpump.validation.reading;

import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.math.BigDecimal;

/** Validation for the meter reading endpoints. Whether a value fits the stored readings is the service's 409. */
public final class MeterReadingValidators {

    public static final int MIN_REASON_LENGTH = 3;
    public static final int MAX_REASON_LENGTH = 255;

    private static final Rule<BigDecimal> METER = Rules.positiveOrZero().and(Rules.maxDecimalPlaces(FuelNozzle.METER_SCALE))
            .and(Rules.max(FuelNozzle.MAX_METER_READING));
    private static final Rule<String> REASON = Rule.of(value -> {
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        return length >= MIN_REASON_LENGTH && length <= MAX_REASON_LENGTH;
    }, "must be between " + MIN_REASON_LENGTH + " and " + MAX_REASON_LENGTH + " characters");

    public static final Validator<MeterReadingRequests.Open> OPEN = Validator.forType(MeterReadingRequests.Open.class)
            .field("shiftId", MeterReadingRequests.Open::shiftId, Rules.notNull(), Rules.min(1L))
            .field("openingReading", MeterReadingRequests.Open::openingReading, Rules.notNull(), METER)
            .build();

    public static final Validator<MeterReadingRequests.Close> CLOSE = Validator.forType(MeterReadingRequests.Close.class)
            .field("closingReading", MeterReadingRequests.Close::closingReading, Rules.notNull(), METER)
            .build();

    public static final Validator<MeterReadingRequests.Correct> CORRECT = Validator.forType(MeterReadingRequests.Correct.class)
            .field("openingReading", MeterReadingRequests.Correct::openingReading, METER)
            .field("closingReading", MeterReadingRequests.Correct::closingReading, METER)
            .field("reason", MeterReadingRequests.Correct::reason, Rules.notBlank(), REASON)
            .objectRule("openingReading", Rule.<MeterReadingRequests.Correct>of(
                    c -> c.openingReading() != null || c.closingReading() != null,
                    "give the corrected opening reading, closing reading or both"))
            .build();

    private MeterReadingValidators() {
        throw new AssertionError("Utility class");
    }
}
