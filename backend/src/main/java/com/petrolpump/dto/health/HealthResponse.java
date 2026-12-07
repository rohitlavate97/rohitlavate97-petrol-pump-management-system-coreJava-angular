package com.petrolpump.dto.health;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** Payload of {@code GET /api/v1/health}. */
@JsonPropertyOrder({"status", "application", "version", "environment", "uptimeSeconds"})
public record HealthResponse(String status, String application, String version, String environment, long uptimeSeconds) {
}
