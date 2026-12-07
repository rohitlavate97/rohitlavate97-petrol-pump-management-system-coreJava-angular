package com.petrolpump.validation.maintenance;

import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.validation.ValidationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NozzleMaintenanceValidatorsTest {

    private static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");
    private final NozzleMaintenanceValidators validators = new NozzleMaintenanceValidators(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("start accepts valid requests and rejects blank description, unknown type, and future startedAt")
    void start() {
        assertTrue(validators.start().validate(
                new NozzleMaintenanceRequests.Start("REPAIR", "Replace worn seal", NOW.minusSeconds(60), "Ramesh")).isValid());
        assertTrue(validators.start().validate(
                new NozzleMaintenanceRequests.Start("CALIBRATION", "Annual calibration", null, null)).isValid());

        ValidationResult invalid = validators.start().validate(
                new NozzleMaintenanceRequests.Start("UNKNOWN", "  a  ", NOW.plusSeconds(1), "x".repeat(101)));
        assertEquals(4, invalid.errors().size());
    }

    @Test
    @DisplayName("complete validates cost scale/bounds, future completedAt, and optional fields")
    void complete() {
        assertTrue(validators.complete().validate(
                new NozzleMaintenanceRequests.Complete(null, null, null, null, null)).isValid());
        assertTrue(validators.complete().validate(
                new NozzleMaintenanceRequests.Complete(new BigDecimal("1250.50"), NOW, "Suresh", "OK", true)).isValid());

        ValidationResult negative = validators.complete().validate(
                new NozzleMaintenanceRequests.Complete(new BigDecimal("-0.01"), NOW.plusSeconds(5), null, null, false));
        assertEquals(2, negative.errors().size());

        ValidationResult precision = validators.complete().validate(
                new NozzleMaintenanceRequests.Complete(new BigDecimal("10.125"), NOW, null, null, true));
        assertEquals(1, precision.errors().size());
    }

    @Test
    @DisplayName("cancel requires a non-blank reason of 3..500 characters")
    void cancel() {
        assertTrue(NozzleMaintenanceValidators.CANCEL.validate(new NozzleMaintenanceRequests.Cancel("Wrong nozzle", true)).isValid());
        assertEquals(1, NozzleMaintenanceValidators.CANCEL.validate(new NozzleMaintenanceRequests.Cancel("  no  ", true)).errors().size());
    }
}
