package com.petrolpump.dto.health;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;

/** Payload of {@code GET /api/v1/health}. */
@JsonPropertyOrder({"status", "application", "version", "environment", "uptimeSeconds", "components"})
public record HealthResponse(String status, String application, String version, String environment, long uptimeSeconds,
                             List<ComponentHealth> components) {

    public HealthResponse {
        components = List.copyOf(components);
    }

    /** One checked component; {@code detail} is omitted from JSON when absent. */
    @JsonPropertyOrder({"name", "status", "detail"})
    public record ComponentHealth(String name, String status, @JsonInclude(JsonInclude.Include.NON_NULL) String detail) {
    }
}
