package com.petrolpump.exception;

import java.io.Serial;

/** 401: no valid credentials. Responses carry {@code WWW-Authenticate: Bearer}. */
public class UnauthenticatedException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public UnauthenticatedException(String message) {
        this("UNAUTHENTICATED", message);
    }

    protected UnauthenticatedException(String errorCode, String message) {
        super(401, errorCode, message);
    }
}
