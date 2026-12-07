package com.petrolpump.exception;

import java.io.Serial;

/** 403: authenticated, but lacking the permission required for this action. */
public class AccessDeniedException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public AccessDeniedException(String message) {
        super(403, "ACCESS_DENIED", message);
    }
}
