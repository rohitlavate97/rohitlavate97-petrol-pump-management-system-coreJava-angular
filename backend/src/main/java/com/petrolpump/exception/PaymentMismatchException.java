package com.petrolpump.exception;

import java.io.Serial;

/** 422: submitted split payments do not equal the server-calculated sale total. */
public class PaymentMismatchException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public PaymentMismatchException(String message) {
        super(422, "PAYMENT_MISMATCH", message);
    }
}
