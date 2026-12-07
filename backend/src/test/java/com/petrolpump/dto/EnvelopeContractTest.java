package com.petrolpump.dto;

import com.petrolpump.util.JsonCodec;
import com.petrolpump.validation.FieldError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pins the exact JSON of the envelopes documented in docs/API_DOCUMENTATION.md. Field order,
 * names and omission rules are part of the API contract consumed by the Angular client.
 */
class EnvelopeContractTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-16T10:00:00+05:30");
    private final JsonCodec codec = JsonCodec.defaultCodec();

    record FuelCategory(long id, String name, String code, BigDecimal pricePerLitre) {
    }

    @Test
    @DisplayName("success envelope")
    void success() {
        String json = codec.writeString(ApiResponse.of("Fuel category created successfully",
                new FuelCategory(1, "Petrol", "PETROL", new BigDecimal("105.50")), NOW));

        assertEquals("{\"success\":true,\"message\":\"Fuel category created successfully\","
                + "\"data\":{\"id\":1,\"name\":\"Petrol\",\"code\":\"PETROL\",\"pricePerLitre\":105.50},"
                + "\"timestamp\":\"2026-11-16T10:00:00+05:30\"}", json);
    }

    @Test
    @DisplayName("success envelope with null data keeps the data field")
    void nullData() {
        assertEquals("{\"success\":true,\"message\":\"Logged out\",\"data\":null,\"timestamp\":\"2026-11-16T10:00:00+05:30\"}",
                codec.writeString(ApiResponse.of("Logged out", null, NOW)));
    }

    @Test
    @DisplayName("error envelope omits requestId and fieldErrors when absent")
    void minimalError() {
        String json = codec.writeString(ErrorResponse.of("No endpoint for GET /x",
                new ErrorResponse.ErrorDetails("ROUTE_NOT_FOUND", 404, "/x", null, List.of()), NOW));

        assertEquals("{\"success\":false,\"message\":\"No endpoint for GET /x\","
                + "\"error\":{\"code\":\"ROUTE_NOT_FOUND\",\"status\":404,\"path\":\"/x\"},"
                + "\"timestamp\":\"2026-11-16T10:00:00+05:30\"}", json);
    }

    @Test
    @DisplayName("validation error envelope with request id and typed rejected values")
    void validationError() {
        String json = codec.writeString(ErrorResponse.of("Validation failed",
                new ErrorResponse.ErrorDetails("VALIDATION_FAILED", 422, "/api/v1/fuel-categories", "req-1",
                        List.of(new FieldError("pricePerLitre", "must be greater than 0", -5),
                                new FieldError("name", "must not be blank", ""))), NOW));

        assertEquals("{\"success\":false,\"message\":\"Validation failed\",\"error\":{\"code\":\"VALIDATION_FAILED\","
                + "\"status\":422,\"path\":\"/api/v1/fuel-categories\",\"requestId\":\"req-1\",\"fieldErrors\":["
                + "{\"field\":\"pricePerLitre\",\"message\":\"must be greater than 0\",\"rejectedValue\":-5},"
                + "{\"field\":\"name\",\"message\":\"must not be blank\",\"rejectedValue\":\"\"}]},"
                + "\"timestamp\":\"2026-11-16T10:00:00+05:30\"}", json);
    }

    @Test
    @DisplayName("page envelope")
    void page() {
        String json = codec.writeString(PageResponse.of(List.of(Map.of("id", 1)), 0, 20, 134, List.of("saleTime,desc")));

        assertEquals("{\"items\":[{\"id\":1}],\"page\":0,\"size\":20,\"totalItems\":134,\"totalPages\":7,"
                + "\"sort\":[\"saleTime,desc\"]}", json);
    }
}
