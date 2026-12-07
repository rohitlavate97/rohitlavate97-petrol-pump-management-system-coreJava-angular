package com.petrolpump.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShiftTest {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);

    @Test
    @DisplayName("a day shift starts and ends on its business day")
    void dayShift() {
        Shift morning = new Shift(1, "Morning", LocalTime.of(6, 0), LocalTime.of(14, 0), false, 10);

        assertEquals(ZonedDateTime.of(2026, 12, 4, 6, 0, 0, 0, INDIA), morning.startsAt(DAY, INDIA));
        assertEquals(ZonedDateTime.of(2026, 12, 4, 14, 0, 0, 0, INDIA), morning.endsAt(DAY, INDIA));
    }

    @Test
    @DisplayName("a night shift belongs to the day it starts and ends the next morning")
    void nightShift() {
        Shift night = new Shift(3, "Night", LocalTime.of(22, 0), LocalTime.of(6, 0), true, 10);

        assertEquals(ZonedDateTime.of(2026, 12, 4, 22, 0, 0, 0, INDIA), night.startsAt(DAY, INDIA));
        assertEquals(ZonedDateTime.of(2026, 12, 5, 6, 0, 0, 0, INDIA), night.endsAt(DAY, INDIA));
    }

    @Test
    @DisplayName("in a zone with daylight saving, a start inside the spring-forward gap moves forward and still exists")
    void dstGap() {
        ZoneId london = ZoneId.of("Europe/London");
        Shift early = new Shift(4, "Early", LocalTime.of(1, 30), LocalTime.of(9, 0), false, 10);

        // 29 March 2026: clocks jump from 01:00 to 02:00, so 01:30 doesn't exist.
        assertEquals(ZonedDateTime.of(2026, 3, 29, 2, 30, 0, 0, london), early.startsAt(LocalDate.of(2026, 3, 29), london));
    }
}
