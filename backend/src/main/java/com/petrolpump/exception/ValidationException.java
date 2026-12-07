package com.petrolpump.exception;

import com.petrolpump.validation.FieldError;

import java.io.Serial;
import java.util.List;

/** 422: the request is well-formed JSON but one or more fields are invalid. */
public class ValidationException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    // transient: FieldError holds an arbitrary Object, which may not be serializable.
    private final transient List<FieldError> fieldErrors;

    public ValidationException(List<FieldError> fieldErrors) {
        super(422, "VALIDATION_FAILED", "Validation failed");
        if (fieldErrors.isEmpty()) {
            throw new IllegalArgumentException("ValidationException needs at least one field error");
        }
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public List<FieldError> fieldErrors() {
        return fieldErrors;
    }
}
