package com.petrolpump.exception;

import java.io.Serial;

/** 400 INVALID_RESET_TOKEN: the reset link is unknown, already used, expired or its account inactive. */
public class InvalidResetTokenException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InvalidResetTokenException() {
        super(400, "INVALID_RESET_TOKEN", "The reset link is invalid or has expired; please request a new one");
    }
}
