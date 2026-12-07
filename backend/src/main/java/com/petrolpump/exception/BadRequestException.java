package com.petrolpump.exception;

import java.io.Serial;

/** 400: the request is malformed (bad encoding, wrong parameter type, unreadable body). */
public class BadRequestException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public BadRequestException(String message) {
        super(400, "BAD_REQUEST", message);
    }

    public BadRequestException(String message, Throwable cause) {
        super(400, "BAD_REQUEST", message, cause);
    }
}
