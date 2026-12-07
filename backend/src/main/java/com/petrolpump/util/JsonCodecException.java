package com.petrolpump.util;

import java.io.Serial;

/**
 * JSON could not be read or written. The message is always safe to show to an API client:
 * it names the problem and the field path but never Java class names or parser internals.
 * The original Jackson exception is kept as the cause for logs.
 */
public class JsonCodecException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public JsonCodecException(String safeMessage, Throwable cause) {
        super(safeMessage, cause);
    }
}
