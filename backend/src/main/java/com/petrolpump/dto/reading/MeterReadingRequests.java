package com.petrolpump.dto.reading;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Request bodies of the meter reading endpoints. */
public final class MeterReadingRequests {

    private MeterReadingRequests() {
        throw new AssertionError("Holder class");
    }

    /**
     * {@code POST /nozzles/{id}/meter-readings}: opens the shift's reading.
     *
     * @param readingDate the business day; omitted means the day whose shift is running now (business time zone)
     */
    public record Open(Long shiftId, LocalDate readingDate, BigDecimal openingReading) {
    }

    /** {@code POST /meter-readings/{id}/close}. */
    public record Close(BigDecimal closingReading) {
    }

    /** {@code PATCH /meter-readings/{id}}: a manager's correction of the nozzle's latest reading; give at least one value. */
    public record Correct(BigDecimal openingReading, BigDecimal closingReading, String reason) {
    }
}
