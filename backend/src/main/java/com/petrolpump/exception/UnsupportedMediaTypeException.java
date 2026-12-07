package com.petrolpump.exception;

import java.io.Serial;

/** 415: the request body is not in a format the endpoint accepts (it requires UTF-8 JSON). */
public class UnsupportedMediaTypeException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public UnsupportedMediaTypeException(String message) {
        super(415, "UNSUPPORTED_MEDIA_TYPE", message);
    }
}
