package com.petrolpump.exception;

import java.io.Serial;

/**
 * A database failure that may succeed if retried: serialization failure, deadlock, lock
 * timeout or a lost connection. Answered with 503 + {@code Retry-After}; the sales module
 * (Phase 13C) retries some of these itself.
 */
public class TransientDataAccessException extends DataAccessException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TransientDataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
