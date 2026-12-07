package com.petrolpump.validation.reading;

import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.validation.FieldError;
import com.petrolpump.validation.ValidationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeterReadingValidatorsTest {

    private static List<String> fields(ValidationResult result) {
        return result.errors().stream().map(FieldError::field).toList();
    }

    @Test
    @DisplayName("open needs a shift and a reading (>= 0, three decimals); the day is optional")
    void open() {
        assertTrue(MeterReadingValidators.OPEN.validate(new MeterReadingRequests.Open(1L, null, new BigDecimal("125430.125"))).isValid());
        assertEquals(List.of("shiftId", "openingReading"),
                fields(MeterReadingValidators.OPEN.validate(new MeterReadingRequests.Open(null, null, null))));
        assertEquals(List.of("openingReading"),
                fields(MeterReadingValidators.OPEN.validate(new MeterReadingRequests.Open(1L, null, new BigDecimal("1.0001")))));
        assertEquals(List.of("openingReading"),
                fields(MeterReadingValidators.OPEN.validate(new MeterReadingRequests.Open(1L, null, new BigDecimal("-1")))));
    }

    @Test
    @DisplayName("close needs the closing reading")
    void close() {
        assertEquals(List.of("closingReading"), fields(MeterReadingValidators.CLOSE.validate(new MeterReadingRequests.Close(null))));
    }

    @Test
    @DisplayName("a correction needs a reason of 3-255 characters after trimming and at least one value")
    void correct() {
        assertTrue(MeterReadingValidators.CORRECT.validate(new MeterReadingRequests.Correct(null, BigDecimal.TEN, "Typo")).isValid());
        assertEquals(List.of("openingReading"),
                fields(MeterReadingValidators.CORRECT.validate(new MeterReadingRequests.Correct(null, null, "Typo"))));
        assertEquals(List.of("reason"),
                fields(MeterReadingValidators.CORRECT.validate(new MeterReadingRequests.Correct(BigDecimal.ONE, null, "  ok "))));
        assertEquals(List.of("reason"),
                fields(MeterReadingValidators.CORRECT.validate(new MeterReadingRequests.Correct(BigDecimal.ONE, null, null))));
    }
}
