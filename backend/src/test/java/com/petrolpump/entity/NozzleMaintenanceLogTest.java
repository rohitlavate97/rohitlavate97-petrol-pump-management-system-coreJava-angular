package com.petrolpump.entity;

import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NozzleMaintenanceLogTest {

    private static final Instant START = Instant.parse("2026-12-07T04:00:00Z");

    private static NozzleMaintenanceLog open() {
        return new NozzleMaintenanceLog(1, MaintenanceType.REPAIR, " Replace leaking swivel joint ", START, " Ramesh Tech ", 7);
    }

    @Test
    @DisplayName("starts IN_PROGRESS with trimmed description and performer, and null duration")
    void start() {
        NozzleMaintenanceLog log = open();

        assertEquals(MaintenanceStatus.IN_PROGRESS, log.status());
        assertEquals("Replace leaking swivel joint", log.description());
        assertEquals("Ramesh Tech", log.performedBy());
        assertNull(log.duration());
        assertNull(log.cost());
        assertThrows(IllegalArgumentException.class,
                () -> new NozzleMaintenanceLog(1, MaintenanceType.REPAIR, "   ", START, null, 7));
    }

    @Test
    @DisplayName("complete computes Duration, scales cost to 2 decimals, and blocks further transitions")
    void complete() {
        NozzleMaintenanceLog log = open();

        assertThrows(IllegalArgumentException.class,
                () -> log.complete(new BigDecimal("100"), START.minusSeconds(1), null, null, 7));
        assertThrows(IllegalArgumentException.class,
                () -> log.complete(new BigDecimal("-1"), START.plusSeconds(60), null, null, 7));
        assertThrows(IllegalArgumentException.class,
                () -> log.complete(new BigDecimal("10.125"), START.plusSeconds(60), null, null, 7));

        log.complete(new BigDecimal("450.5"), START.plus(Duration.ofMinutes(95)), null, "  Replaced seal  ", 8);

        assertEquals(MaintenanceStatus.COMPLETED, log.status());
        assertEquals(Duration.ofMinutes(95), log.duration());
        assertEquals(new BigDecimal("450.50"), log.cost());
        assertEquals("Ramesh Tech", log.performedBy(), "preserves starting performer when omitted");
        assertEquals("Replaced seal", log.notes());
        assertEquals(8L, log.completedBy());
        assertThrows(IllegalStateException.class, () -> log.complete(BigDecimal.ZERO, START.plusSeconds(120), null, null, 8));
        assertThrows(IllegalStateException.class, () -> log.cancel(START.plusSeconds(120), "Too late", 8));
    }

    @Test
    @DisplayName("cancel records reason and blocks completion; restorer and copy constructor preserve state")
    void cancelAndRestore() {
        NozzleMaintenanceLog log = new NozzleMaintenanceLog(2, MaintenanceType.CALIBRATION, "W&M inspection", START, null, 7);
        log.cancel(START.plusSeconds(300), "  Opened on wrong nozzle  ", 9);

        assertEquals(MaintenanceStatus.CANCELLED, log.status());
        assertEquals("Opened on wrong nozzle", log.notes());
        assertNull(log.duration());
        assertNull(log.cost());
        assertEquals(9L, log.cancelledBy());
        assertThrows(IllegalStateException.class, () -> log.complete(BigDecimal.ZERO, START.plusSeconds(400), null, null, 9));

        NozzleMaintenanceLog restored = NozzleMaintenanceLogRestorer.restore(12, 2, MaintenanceType.INSPECTION, "Leak test",
                MaintenanceStatus.COMPLETED, START, START.plusSeconds(1800), null, new BigDecimal("250.00"),
                "Suresh", "All OK", 7, 8L, null, START, START.plusSeconds(1800));
        NozzleMaintenanceLog copy = new NozzleMaintenanceLog(restored);
        assertEquals(Duration.ofMinutes(30), copy.duration());
        assertEquals(new BigDecimal("250.00"), copy.cost());
        assertEquals("Suresh", copy.performedBy());
    }
}
