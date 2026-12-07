package com.petrolpump.exception;

import java.io.Serial;

/**
 * Thrown when application configuration is missing, malformed or out of range.
 *
 * <p>It is unchecked on purpose: a broken configuration cannot be recovered from at runtime,
 * so forcing every caller to declare it would only add noise. The bootstrap code catches it
 * once, logs a clear message and exits with a non-zero status.
 */
public class ConfigurationException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public ConfigurationException(String message) {
        super(message);
    }

    public ConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
