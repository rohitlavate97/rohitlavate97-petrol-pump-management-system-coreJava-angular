package com.petrolpump.exception;

import java.io.Serial;

/**
 * A database operation failed. Unchecked, so repositories don't leak {@code SQLException}
 * through service signatures. Not an {@link ApiException}: unless a subclass says otherwise it
 * is a server-side failure (500), logged with its cause.
 */
public class DataAccessException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
