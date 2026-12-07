package com.petrolpump.exception;

import java.io.Serial;

/**
 * The application cannot start because the database is unreachable, rejects the credentials,
 * or a migration failed. Like {@link ConfigurationException}, it is fatal at startup: the
 * bootstrap code logs the message and exits with status 1.
 */
public class DatabaseStartupException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public DatabaseStartupException(String message, Throwable cause) {
        super(message, cause);
    }
}
