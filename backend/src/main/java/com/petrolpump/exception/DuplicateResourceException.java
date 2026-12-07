package com.petrolpump.exception;

import java.io.Serial;

/** 409: a unique value (code, name, email, invoice number...) is already taken. */
public class DuplicateResourceException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Example: {@code new DuplicateResourceException("Fuel category", "code", "PETROL")}. */
    public DuplicateResourceException(String resource, String field, Object value) {
        super(409, "DUPLICATE_RESOURCE", resource + " with " + field + " '" + value + "' already exists");
    }
}
