package com.petrolpump.enums;

import java.util.Objects;

/**
 * Lifecycle state of a nozzle maintenance log; matches {@code nozzle_maintenance_logs_status_check}.
 * Transitions are one-way from {@link #IN_PROGRESS} to a terminal state ({@link #COMPLETED} or {@link #CANCELLED}).
 */
public enum MaintenanceStatus {
    /** Work is underway and the nozzle is held out of service. */
    IN_PROGRESS(true),
    /** Work finished with recorded completion time and cost. */
    COMPLETED(false),
    /** Log opened in error or aborted before completion; excluded from cost and duration totals. */
    CANCELLED(false);

    private final boolean open;

    MaintenanceStatus(boolean open) {
        this.open = open;
    }

    /** Whether work is still open (holds the nozzle out of service). */
    public boolean isOpen() {
        return open;
    }

    /** Whether this state can no longer change. */
    public boolean isTerminal() {
        return !open;
    }

    /** Only {@link #IN_PROGRESS} logs may transition to {@link #COMPLETED} or {@link #CANCELLED}. */
    public boolean canTransitionTo(MaintenanceStatus next) {
        Objects.requireNonNull(next, "next");
        return this == IN_PROGRESS && (next == COMPLETED || next == CANCELLED);
    }
}
