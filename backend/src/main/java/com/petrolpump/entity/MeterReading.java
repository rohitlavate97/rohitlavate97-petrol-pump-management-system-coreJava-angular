package com.petrolpump.entity;

import com.petrolpump.enums.MeterReadingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * One shift's meter reading of one nozzle (table {@code nozzle_meter_readings}).
 *
 * <p>The totalizer only counts up: {@code previous <= opening <= closing}. The opening gap
 * ({@code opening - previous}) is fuel that went through the meter while nobody recorded it; the
 * dispensed quantity ({@code closing - opening}) is what the shift sold through this nozzle. Both
 * are computed here and, for queries, by generated columns in the database. Readings keep exactly
 * three decimals and are never rounded.
 */
public final class MeterReading extends BaseEntity {

    private final long nozzleId;
    private final long shiftId;
    private final LocalDate readingDate;
    private final BigDecimal previousReading;
    private BigDecimal openingReading;
    private BigDecimal closingReading;
    private final long openedBy;
    private final Instant openedAt;
    private Long closedBy;
    private Instant closedAt;

    /**
     * Opens a reading.
     *
     * @throws IllegalArgumentException if the opening reading is below where the totalizer stood
     */
    public MeterReading(long nozzleId, long shiftId, LocalDate readingDate, BigDecimal previousReading, BigDecimal openingReading,
                        long openedBy, Instant openedAt) {
        this.nozzleId = nozzleId;
        this.shiftId = shiftId;
        this.readingDate = Objects.requireNonNull(readingDate, "readingDate");
        this.previousReading = FuelNozzle.meterReading(previousReading, "previous reading");
        this.openingReading = checkedOpening(openingReading);
        this.openedBy = openedBy;
        this.openedAt = Objects.requireNonNull(openedAt, "openedAt");
    }

    public MeterReading(MeterReading source) {
        super(source);
        this.nozzleId = source.nozzleId;
        this.shiftId = source.shiftId;
        this.readingDate = source.readingDate;
        this.previousReading = source.previousReading;
        this.openingReading = source.openingReading;
        this.closingReading = source.closingReading;
        this.openedBy = source.openedBy;
        this.openedAt = source.openedAt;
        this.closedBy = source.closedBy;
        this.closedAt = source.closedAt;
    }

    private BigDecimal checkedOpening(BigDecimal opening) {
        BigDecimal checked = FuelNozzle.meterReading(opening, "opening reading");
        if (checked.compareTo(previousReading) < 0) {
            throw new IllegalArgumentException("opening reading " + checked + " is below the meter's last reading " + previousReading);
        }
        return checked;
    }

    private BigDecimal checkedClosing(BigDecimal closing) {
        BigDecimal checked = FuelNozzle.meterReading(closing, "closing reading");
        if (checked.compareTo(openingReading) < 0) {
            throw new IllegalArgumentException("closing reading " + checked + " is below the opening reading " + openingReading);
        }
        return checked;
    }

    /**
     * Closes the reading at the end of the shift.
     *
     * @throws IllegalStateException    if it is already closed
     * @throws IllegalArgumentException if the closing reading is below the opening one
     */
    public void close(BigDecimal closing, long by, Instant at) {
        if (status() == MeterReadingStatus.CLOSED) {
            throw new IllegalStateException("meter reading " + id() + " is already closed");
        }
        this.closingReading = checkedClosing(closing);
        this.closedBy = by;
        this.closedAt = Objects.requireNonNull(at, "at");
    }

    /**
     * Replaces mistyped values (a manager's correction). The closing value may only be given for a
     * closed reading; {@code null} keeps the current one.
     */
    public void correct(BigDecimal opening, BigDecimal closing) {
        if (closing != null && status() == MeterReadingStatus.OPEN) {
            throw new IllegalStateException("an open reading has no closing value to correct");
        }
        BigDecimal newOpening = opening == null ? openingReading : opening;
        BigDecimal previousOpening = openingReading;
        this.openingReading = checkedOpening(newOpening);
        try {
            if (closingReading != null) {
                this.closingReading = checkedClosing(closing == null ? closingReading : closing);
            }
        } catch (IllegalArgumentException e) {
            this.openingReading = previousOpening;   // all or nothing
            throw e;
        }
    }

    /** Package-private: the restorer rebuilds a closed reading as stored. */
    void restoreClosing(BigDecimal closing, Long by, Instant at) {
        if (closing != null) {
            close(closing, Objects.requireNonNull(by, "closedBy"), at);
        }
    }

    public MeterReadingStatus status() {
        return closingReading == null ? MeterReadingStatus.OPEN : MeterReadingStatus.CLOSED;
    }

    /** Fuel that went through the meter between the last reading and this opening; zero when nothing is missing. */
    public BigDecimal openingGapLitres() {
        return openingReading.subtract(previousReading);
    }

    /** What the nozzle dispensed during the shift, or {@code null} while open. */
    public BigDecimal dispensedLitres() {
        return closingReading == null ? null : closingReading.subtract(openingReading);
    }

    /** The totalizer after this reading: the closing value when closed, the opening one while open. */
    public BigDecimal latestValue() {
        return closingReading == null ? openingReading : closingReading;
    }

    public long nozzleId() {
        return nozzleId;
    }

    public long shiftId() {
        return shiftId;
    }

    public LocalDate readingDate() {
        return readingDate;
    }

    public BigDecimal previousReading() {
        return previousReading;
    }

    public BigDecimal openingReading() {
        return openingReading;
    }

    public BigDecimal closingReading() {
        return closingReading;
    }

    public long openedBy() {
        return openedBy;
    }

    public Instant openedAt() {
        return openedAt;
    }

    public Long closedBy() {
        return closedBy;
    }

    public Instant closedAt() {
        return closedAt;
    }
}
