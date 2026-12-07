package com.petrolpump.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.time.OffsetDateTime;

/**
 * Success envelope for every JSON response:
 * {@code {"success":true,"message":"...","data":{...},"timestamp":"..."}}.
 *
 * <p>Generic in {@code T}: {@code data} can be a single DTO, a list, a {@link PageResponse}
 * or {@code null}. Jackson serializes it by its runtime type.
 *
 * @param <T> type of the payload
 */
@JsonPropertyOrder({"success", "message", "data", "timestamp"})
public record ApiResponse<T>(boolean success, String message, T data, OffsetDateTime timestamp) {

    public static <T> ApiResponse<T> of(String message, T data, OffsetDateTime timestamp) {
        return new ApiResponse<>(true, message, data, timestamp);
    }
}
