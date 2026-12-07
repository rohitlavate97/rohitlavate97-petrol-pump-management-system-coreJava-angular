package com.petrolpump.exception;

import java.io.Serial;

/**
 * The database rejected a write because it would break a constraint. The constraint is the
 * last line of defence (e.g. {@code CHECK (current_stock_litres >= 0)} under a race), so these
 * usually mean "conflict with the current data", answered with 409.
 */
public class DataIntegrityViolationException extends DataAccessException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** PostgreSQL integrity error classes (SQLSTATE 23xxx). */
    public enum Kind {
        UNIQUE,
        FOREIGN_KEY,
        CHECK,
        NOT_NULL,
        EXCLUSION
    }

    private final Kind kind;
    private final String constraint;

    /**
     * @param constraint constraint name if the database reported one, else {@code null}
     */
    public DataIntegrityViolationException(Kind kind, String constraint, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.constraint = constraint;
    }

    public Kind kind() {
        return kind;
    }

    /** E.g. {@code fuel_categories_code_key}; services map known names to friendly messages. */
    public String constraint() {
        return constraint;
    }
}
