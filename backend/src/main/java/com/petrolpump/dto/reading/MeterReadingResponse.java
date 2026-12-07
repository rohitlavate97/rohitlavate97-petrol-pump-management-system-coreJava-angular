package com.petrolpump.dto.reading;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A shift's meter reading of a nozzle.
 *
 * @param openingGapLitres opening - previous: fuel that went through the meter unrecorded (0 when none)
 * @param dispensedLitres  closing - opening, {@code null} while open
 */
@JsonPropertyOrder({"id", "nozzleId", "nozzleLabel", "shiftId", "shiftName", "readingDate", "status", "previousReading",
        "openingReading", "closingReading", "openingGapLitres", "dispensedLitres", "recordedSalesLitres",
        "salesVarianceLitres", "openedBy", "openedAt", "closedBy", "closedAt"})
public record MeterReadingResponse(long id, long nozzleId, String nozzleLabel, long shiftId, String shiftName, LocalDate readingDate,
                                   String status, BigDecimal previousReading, BigDecimal openingReading, BigDecimal closingReading,
                                   BigDecimal openingGapLitres, BigDecimal dispensedLitres, BigDecimal recordedSalesLitres,
                                   BigDecimal salesVarianceLitres, long openedBy, Instant openedAt,
                                   Long closedBy, Instant closedAt) {

    /** Legacy 16-component constructor without recorded-sales reconciliation fields. */
    public MeterReadingResponse(long id, long nozzleId, String nozzleLabel, long shiftId, String shiftName, LocalDate readingDate,
                                String status, BigDecimal previousReading, BigDecimal openingReading, BigDecimal closingReading,
                                BigDecimal openingGapLitres, BigDecimal dispensedLitres, long openedBy, Instant openedAt,
                                Long closedBy, Instant closedAt) {
        this(id, nozzleId, nozzleLabel, shiftId, shiftName, readingDate, status, previousReading, openingReading,
                closingReading, openingGapLitres, dispensedLitres, null, null, openedBy, openedAt, closedBy, closedAt);
    }
}
