package com.petrolpump.entity;

import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * A maintenance log for one nozzle (table {@code nozzle_maintenance_logs}).
 *
 * <p>Starts {@link MaintenanceStatus#IN_PROGRESS} (taking the nozzle out of service) and
 * transitions once to either {@link MaintenanceStatus#COMPLETED} (with completion time and
 * {@code NUMERIC(12,2)} cost) or {@link MaintenanceStatus#CANCELLED} (with a reason).
 */
public final class NozzleMaintenanceLog extends BaseEntity {

    public static final int COST_SCALE = 2;
    /** NUMERIC(12,2): ten digits before the point. */
    public static final BigDecimal MAX_COST = new BigDecimal("9999999999.99");

    private final long nozzleId;
    private final MaintenanceType maintenanceType;
    private final String description;
    private MaintenanceStatus status;
    private final Instant startedAt;
    private Instant completedAt;
    private Instant cancelledAt;
    private BigDecimal cost;
    private String performedBy;
    private String notes;
    private final long startedBy;
    private Long completedBy;
    private Long cancelledBy;

    public NozzleMaintenanceLog(long nozzleId, MaintenanceType maintenanceType, String description, Instant startedAt,
                                String performedBy, long startedBy) {
        this.nozzleId = nozzleId;
        this.maintenanceType = Objects.requireNonNull(maintenanceType, "maintenanceType");
        this.description = normalizeRequired(description, "description");
        this.status = MaintenanceStatus.IN_PROGRESS;
        this.startedAt = Objects.requireNonNull(startedAt, "startedAt");
        this.performedBy = normalizeOptional(performedBy);
        this.startedBy = startedBy;
    }

    public NozzleMaintenanceLog(NozzleMaintenanceLog source) {
        super(source);
        this.nozzleId = source.nozzleId;
        this.maintenanceType = source.maintenanceType;
        this.description = source.description;
        this.status = source.status;
        this.startedAt = source.startedAt;
        this.completedAt = source.completedAt;
        this.cancelledAt = source.cancelledAt;
        this.cost = source.cost;
        this.performedBy = source.performedBy;
        this.notes = source.notes;
        this.startedBy = source.startedBy;
        this.completedBy = source.completedBy;
        this.cancelledBy = source.cancelledBy;
    }

    /** Exactly {@link #COST_SCALE} decimals, never rounded; non-negative and within {@code NUMERIC(12,2)}. */
    public static BigDecimal cost(BigDecimal value) {
        Objects.requireNonNull(value, "cost");
        if (value.signum() < 0 || value.compareTo(MAX_COST) > 0) {
            throw new IllegalArgumentException("cost must be between 0 and " + MAX_COST);
        }
        try {
            return value.setScale(COST_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("cost must have at most " + COST_SCALE + " decimals", e);
        }
    }

    public static String normalizeRequired(String text, String label) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException(label + " must not be blank");
        }
        return text.strip();
    }

    public static String normalizeOptional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /**
     * Completes an open maintenance log, recording its completion time and cost.
     *
     * @param cost        optional; {@code null} records {@code 0.00}
     * @param performedBy if non-blank, sets or updates who performed the work; {@code null} keeps the starting value
     * @throws IllegalStateException    if the log is no longer {@link MaintenanceStatus#IN_PROGRESS}
     * @throws IllegalArgumentException if {@code completedAt} precedes {@code startedAt} or {@code cost} is invalid
     */
    public void complete(BigDecimal cost, Instant completedAt, String performedBy, String notes, long completedBy) {
        if (!status.canTransitionTo(MaintenanceStatus.COMPLETED)) {
            throw new IllegalStateException("maintenance log " + id() + " is already " + status);
        }
        Objects.requireNonNull(completedAt, "completedAt");
        if (completedAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("completedAt (" + completedAt + ") must not be before startedAt (" + startedAt + ")");
        }
        this.cost = cost(cost == null ? BigDecimal.ZERO : cost);
        this.completedAt = completedAt;
        String normalizedPerformer = normalizeOptional(performedBy);
        if (normalizedPerformer != null) {
            this.performedBy = normalizedPerformer;
        }
        String normalizedNotes = normalizeOptional(notes);
        if (normalizedNotes != null) {
            this.notes = normalizedNotes;
        }
        this.completedBy = completedBy;
        this.status = MaintenanceStatus.COMPLETED;
    }

    /**
     * Cancels an open maintenance log with a reason.
     *
     * @throws IllegalStateException    if the log is no longer {@link MaintenanceStatus#IN_PROGRESS}
     * @throws IllegalArgumentException if {@code cancelledAt} precedes {@code startedAt} or {@code reason} is blank
     */
    public void cancel(Instant cancelledAt, String reason, long cancelledBy) {
        if (!status.canTransitionTo(MaintenanceStatus.CANCELLED)) {
            throw new IllegalStateException("maintenance log " + id() + " is already " + status);
        }
        Objects.requireNonNull(cancelledAt, "cancelledAt");
        if (cancelledAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("cancelledAt (" + cancelledAt + ") must not be before startedAt (" + startedAt + ")");
        }
        this.notes = normalizeRequired(reason, "reason");
        this.cancelledAt = cancelledAt;
        this.cancelledBy = cancelledBy;
        this.status = MaintenanceStatus.CANCELLED;
    }

    /** Package-private: restores stored state for row mappers. */
    void restoreState(MaintenanceStatus status, Instant completedAt, Instant cancelledAt, BigDecimal cost, String notes,
                      Long completedBy, Long cancelledBy) {
        switch (Objects.requireNonNull(status, "status")) {
            case IN_PROGRESS -> {
                if (completedAt != null || cancelledAt != null || cost != null || completedBy != null || cancelledBy != null) {
                    throw new IllegalArgumentException("IN_PROGRESS log cannot have completion or cancellation fields");
                }
                this.notes = normalizeOptional(notes);
            }
            case COMPLETED -> complete(cost, completedAt, null, notes, Objects.requireNonNull(completedBy, "completedBy"));
            case CANCELLED -> cancel(cancelledAt, notes, Objects.requireNonNull(cancelledBy, "cancelledBy"));
        }
    }

    /** Elapsed time of completed work, or {@code null} while open or when cancelled. */
    public Duration duration() {
        return status == MaintenanceStatus.COMPLETED ? Duration.between(startedAt, completedAt) : null;
    }

    public long nozzleId() {
        return nozzleId;
    }

    public MaintenanceType maintenanceType() {
        return maintenanceType;
    }

    public String description() {
        return description;
    }

    public MaintenanceStatus status() {
        return status;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public Instant completedAt() {
        return completedAt;
    }

    public Instant cancelledAt() {
        return cancelledAt;
    }

    public BigDecimal cost() {
        return cost;
    }

    public String performedBy() {
        return performedBy;
    }

    public String notes() {
        return notes;
    }

    public long startedBy() {
        return startedBy;
    }

    public Long completedBy() {
        return completedBy;
    }

    public Long cancelledBy() {
        return cancelledBy;
    }
}
