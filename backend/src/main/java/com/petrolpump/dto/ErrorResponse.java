package com.petrolpump.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.petrolpump.validation.FieldError;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Error envelope:
 * {@code {"success":false,"message":"...","error":{"code":"...","status":404,"path":"...",
 * "requestId":"...","fieldErrors":[...]},"timestamp":"..."}}.
 */
@JsonPropertyOrder({"success", "message", "error", "timestamp"})
public record ErrorResponse(boolean success, String message, ErrorDetails error, OffsetDateTime timestamp) {

    public ErrorResponse {
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(error, "error");
    }

    public static ErrorResponse of(String message, ErrorDetails error, OffsetDateTime timestamp) {
        return new ErrorResponse(false, message, error, timestamp);
    }

    /**
     * @param requestId   omitted from JSON when absent
     * @param fieldErrors omitted from JSON when empty (only validation errors have them)
     */
    @JsonPropertyOrder({"code", "status", "path", "requestId", "fieldErrors"})
    public record ErrorDetails(String code,
                               int status,
                               String path,
                               @JsonInclude(JsonInclude.Include.NON_NULL) String requestId,
                               @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> fieldErrors) {

        public ErrorDetails {
            Objects.requireNonNull(code, "code");
            fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
        }
    }
}
