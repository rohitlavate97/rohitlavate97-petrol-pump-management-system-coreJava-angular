package com.petrolpump.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Rebuilds stored meter readings for row mappers. */
public final class MeterReadingRestorer {

    private MeterReadingRestorer() {
        throw new AssertionError("Utility class");
    }

    public static MeterReading restore(long id, long nozzleId, long shiftId, LocalDate readingDate, BigDecimal previousReading,
                                       BigDecimal openingReading, BigDecimal closingReading, long openedBy, Instant openedAt,
                                       Long closedBy, Instant closedAt, Instant createdAt, Instant updatedAt) {
        MeterReading reading = new MeterReading(nozzleId, shiftId, readingDate, previousReading, openingReading, openedBy, openedAt);
        reading.restoreClosing(closingReading, closedBy, closedAt);
        reading.assignId(id);
        reading.markCreated(createdAt);
        reading.markUpdated(updatedAt);
        return reading;
    }
}
