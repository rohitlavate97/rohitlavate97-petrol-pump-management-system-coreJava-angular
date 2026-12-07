package com.petrolpump.service.health;

import com.petrolpump.enums.HealthStatus;

import java.util.Objects;

/**
 * Outcome of one {@link HealthIndicator}.
 *
 * @param name   component name, e.g. {@code database}
 * @param status UP or DOWN
 * @param detail short, non-sensitive explanation (may be {@code null}); the health endpoint is
 *               public, so never include hostnames, credentials or exception messages
 */
public record HealthCheckResult(String name, HealthStatus status, String detail) {

    public HealthCheckResult {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(status, "status");
    }

    public static HealthCheckResult up(String name, String detail) {
        return new HealthCheckResult(name, HealthStatus.UP, detail);
    }

    public static HealthCheckResult down(String name, String detail) {
        return new HealthCheckResult(name, HealthStatus.DOWN, detail);
    }
}
