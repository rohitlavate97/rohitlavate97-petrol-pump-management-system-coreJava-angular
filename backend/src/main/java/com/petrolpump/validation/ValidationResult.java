package com.petrolpump.validation;

import com.petrolpump.exception.ValidationException;

import java.util.List;

/**
 * Outcome of validating one object: all field errors found, in rule declaration order.
 */
public record ValidationResult(List<FieldError> errors) {

    private static final ValidationResult VALID = new ValidationResult(List.of());

    public ValidationResult {
        errors = List.copyOf(errors);
    }

    public static ValidationResult valid() {
        return VALID;
    }

    public boolean isValid() {
        return errors.isEmpty();
    }

    /** @throws ValidationException (422) carrying every field error */
    public void throwIfInvalid() {
        if (!isValid()) {
            throw new ValidationException(errors);
        }
    }
}
