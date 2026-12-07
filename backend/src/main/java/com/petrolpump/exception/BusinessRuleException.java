package com.petrolpump.exception;

import java.io.Serial;

/** 409: the request is well-formed but violates a business rule (insufficient stock, invalid state transition...). */
public class BusinessRuleException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * @param errorCode rule-specific code, e.g. {@code INSUFFICIENT_STOCK}, {@code INVALID_STATE_TRANSITION}
     * @param message   explanation safe to show to the user
     */
    public BusinessRuleException(String errorCode, String message) {
        super(409, errorCode, message);
    }
}
