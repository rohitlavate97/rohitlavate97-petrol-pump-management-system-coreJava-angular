package com.petrolpump.exception;

import java.io.Serial;

/** 413: the request body exceeds the configured limit. */
public class PayloadTooLargeException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public PayloadTooLargeException(long limitBytes) {
        super(413, "PAYLOAD_TOO_LARGE", "Request body exceeds the limit of " + limitBytes + " bytes");
    }
}
