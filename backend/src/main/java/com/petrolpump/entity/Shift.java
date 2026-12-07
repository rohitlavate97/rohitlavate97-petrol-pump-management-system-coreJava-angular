package com.petrolpump.entity;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * A work shift (table {@code shifts}). Read-only until shift management arrives in Phase 15A.
 *
 * @param crossesMidnight the shift ends on the next calendar day (22:00-06:00)
 * @param graceMinutes    how early before the start a shift's work may be recorded (and, in 15B, how late is not late)
 */
public record Shift(long id, String name, LocalTime startTime, LocalTime endTime, boolean crossesMidnight, int graceMinutes) {

    public Shift {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(startTime, "startTime");
        Objects.requireNonNull(endTime, "endTime");
    }

    /**
     * When the shift of {@code businessDate} starts, in the business time zone. {@link ZonedDateTime#of}
     * resolves a start time inside a DST gap by moving it forward, so the result always exists.
     */
    public ZonedDateTime startsAt(LocalDate businessDate, ZoneId zone) {
        return ZonedDateTime.of(businessDate, startTime, zone);
    }

    /** When the shift of {@code businessDate} ends: the next day for a shift that crosses midnight. */
    public ZonedDateTime endsAt(LocalDate businessDate, ZoneId zone) {
        return ZonedDateTime.of(crossesMidnight ? businessDate.plusDays(1) : businessDate, endTime, zone);
    }

    /**
     * The business day whose shift is running (or about to) at {@code now}: for a night shift,
     * 01:30 on the 5th still belongs to the shift that started on the 4th.
     */
    public LocalDate businessDateAt(ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        return crossesMidnight && now.toLocalTime().isBefore(endTime) ? today.minusDays(1) : today;
    }

    /** The earliest moment the shift's work may be recorded: {@code graceMinutes} before it starts. */
    public ZonedDateTime opensForRecordingAt(LocalDate businessDate, ZoneId zone) {
        return startsAt(businessDate, zone).minusMinutes(graceMinutes);
    }
}
