package com.petrolpump.validation.nozzle;

import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.validation.FieldError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NozzleValidatorsTest {

    private static List<String> errors(NozzleRequests.Create request) {
        return NozzleValidators.CREATE.validate(request).errors().stream().map(FieldError::field).toList();
    }

    @Test
    @DisplayName("number 1-99 and a tank are required; the opening reading is optional")
    void required() {
        assertTrue(errors(new NozzleRequests.Create(1, 4L, null)).isEmpty());
        assertTrue(errors(new NozzleRequests.Create(99, 4L, new BigDecimal("125430.125"))).isEmpty());
        assertEquals(List.of("nozzleNumber", "tankId"), errors(new NozzleRequests.Create(null, null, null)));
        assertEquals(List.of("nozzleNumber"), errors(new NozzleRequests.Create(0, 4L, null)));
        assertEquals(List.of("nozzleNumber"), errors(new NozzleRequests.Create(100, 4L, null)));
        assertEquals(List.of("tankId"), errors(new NozzleRequests.Create(1, 0L, null)));
    }

    @Test
    @DisplayName("the opening reading is non-negative, at most three decimals and fits NUMERIC(14,3)")
    void openingReading() {
        for (String bad : new String[] {"-0.001", "1.0001", "100000000000"}) {
            assertEquals(List.of("openingMeterReading"), errors(new NozzleRequests.Create(1, 4L, new BigDecimal(bad))), bad);
        }
        assertTrue(errors(new NozzleRequests.Create(1, 4L, new BigDecimal("99999999999.999"))).isEmpty());
        assertTrue(errors(new NozzleRequests.Create(1, 4L, new BigDecimal("12.5000"))).isEmpty(), "trailing zeros are fine");
    }

    @Test
    @DisplayName("update needs both fields; status one of the three names")
    void updateAndStatus() {
        assertEquals(List.of("nozzleNumber", "tankId"), NozzleValidators.UPDATE.validate(new NozzleRequests.Update(null, null))
                .errors().stream().map(FieldError::field).toList());
        assertTrue(NozzleValidators.CHANGE_STATUS.validate(new NozzleRequests.ChangeStatus("MAINTENANCE")).isValid());
        assertEquals(1, NozzleValidators.CHANGE_STATUS.validate(new NozzleRequests.ChangeStatus("maintenance")).errors().size());
    }
}
