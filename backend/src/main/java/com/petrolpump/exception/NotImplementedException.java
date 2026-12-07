package com.petrolpump.exception;

import java.io.Serial;

/** 501: the server does not support the request method. */
public class NotImplementedException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public NotImplementedException(String message) {
        super(501, "NOT_IMPLEMENTED", message);
    }
}
