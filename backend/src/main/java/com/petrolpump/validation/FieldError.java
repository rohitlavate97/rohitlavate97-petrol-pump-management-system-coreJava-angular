package com.petrolpump.validation;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.Objects;

/**
 * One failed validation rule for one request field.
 *
 * @param field         JSON field name, dotted for nested fields (e.g. {@code items[0].quantity})
 * @param message       what is wrong, safe to show next to the form field
 * @param rejectedValue the value received, serialized as-is (may be {@code null}); never echo secrets
 *                      such as passwords
 */
@JsonPropertyOrder({"field", "message", "rejectedValue"})
public record FieldError(String field, String message, Object rejectedValue) {

    public FieldError {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(message, "message");
    }
}
