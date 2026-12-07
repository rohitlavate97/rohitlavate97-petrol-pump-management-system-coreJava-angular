package com.petrolpump.entity;

import com.petrolpump.enums.NozzleStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FuelNozzleTest {

    private static final Instant AT = Instant.parse("2026-12-04T04:30:00Z");

    @Test
    @DisplayName("a new nozzle is active and its totalizer starts at the opening reading, kept at three decimals")
    void create() {
        FuelNozzle nozzle = new FuelNozzle(1, 2, 3, new BigDecimal("125430.5"));

        assertEquals(NozzleStatus.ACTIVE, nozzle.status());
        assertEquals(new BigDecimal("125430.500"), nozzle.openingMeterReading());
        assertEquals(new BigDecimal("125430.500"), nozzle.currentMeterReading());
        assertEquals(new BigDecimal("0.000"), new FuelNozzle(1, 1, 3, null).openingMeterReading(), "no reading means a new meter");
    }

    @Test
    @DisplayName("numbers run from 1 to 99; readings are non-negative, at most three decimals, never rounded, within NUMERIC(14,3)")
    void limits() {
        assertThrows(IllegalArgumentException.class, () -> new FuelNozzle(1, 0, 3, null));
        assertThrows(IllegalArgumentException.class, () -> new FuelNozzle(1, 100, 3, null));
        assertThrows(IllegalArgumentException.class, () -> new FuelNozzle(1, 1, 3, new BigDecimal("-0.001")));
        assertThrows(IllegalArgumentException.class, () -> new FuelNozzle(1, 1, 3, new BigDecimal("1.0005")));
        assertThrows(IllegalArgumentException.class, () -> new FuelNozzle(1, 1, 3, new BigDecimal("100000000000")));
        assertEquals(FuelNozzle.MAX_METER_READING, new FuelNozzle(1, 99, 3, FuelNozzle.MAX_METER_READING).openingMeterReading());
        FuelNozzle nozzle = new FuelNozzle(1, 1, 3, null);
        assertThrows(IllegalArgumentException.class, () -> nozzle.renumber(100));
        assertEquals(1, nozzle.nozzleNumber());
    }

    @Test
    @DisplayName("an active nozzle can't be moved to another tank; out of service it can")
    void connectTo() {
        FuelNozzle nozzle = new FuelNozzle(1, 1, 3, null);

        assertThrows(IllegalStateException.class, () -> nozzle.connectTo(4));
        nozzle.connectTo(3);   // staying on its own tank is no move
        nozzle.changeStatus(NozzleStatus.MAINTENANCE);
        nozzle.connectTo(4);

        assertEquals(4, nozzle.tankId());
    }

    @Test
    @DisplayName("restoring keeps a totalizer that moved on, but never one below the opening reading")
    void restore() {
        FuelNozzle nozzle = FuelNozzleRestorer.restore(5, 1, 2, 3, new BigDecimal("100"), new BigDecimal("180.250"),
                NozzleStatus.INACTIVE, AT, AT);

        assertEquals(new BigDecimal("180.250"), nozzle.currentMeterReading());
        assertEquals(NozzleStatus.INACTIVE, new FuelNozzle(nozzle).status());
        assertEquals(new BigDecimal("180.250"), new FuelNozzle(nozzle).currentMeterReading());
        assertThrows(IllegalArgumentException.class, () -> FuelNozzleRestorer.restore(5, 1, 2, 3, new BigDecimal("100"),
                new BigDecimal("99.999"), NozzleStatus.ACTIVE, AT, AT));
    }

    @Test
    @DisplayName("readings move the totalizer forward only; a correction may move it back, never below the fitted reading")
    void meter() {
        FuelNozzle nozzle = new FuelNozzle(1, 1, 3, new BigDecimal("100"));

        nozzle.advanceMeterTo(new BigDecimal("150.5"));
        assertEquals(new BigDecimal("150.500"), nozzle.currentMeterReading());
        assertThrows(IllegalArgumentException.class, () -> nozzle.advanceMeterTo(new BigDecimal("150.499")));

        nozzle.correctMeterTo(new BigDecimal("120"));
        assertEquals(new BigDecimal("120.000"), nozzle.currentMeterReading());
        assertThrows(IllegalArgumentException.class, () -> nozzle.correctMeterTo(new BigDecimal("99.999")));
    }
}
