package com.petrolpump.exception;

import java.io.Serial;
import java.util.Objects;

/**
 * Base class for exceptions that map directly to an HTTP error response.
 *
 * <p>Each subclass fixes its status and error code, so throwing code only states
 * <em>what</em> went wrong; the root handler turns it into the error envelope. Phase 3B
 * extends this hierarchy (not found, conflict, validation, ...) and adds a central mapper.
 */
public class ApiException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int status;
    private final String errorCode;

    public ApiException(int status, String errorCode, String message) {
        this(status, errorCode, message, null);
    }

    public ApiException(int status, String errorCode, String message, Throwable cause) {
        super(message, cause);
        if (status < 400 || status > 599) {
            throw new IllegalArgumentException("ApiException status must be 4xx or 5xx but was " + status);
        }
        this.status = status;
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public int status() {
        return status;
    }

    public String errorCode() {
        return errorCode;
    }
}
