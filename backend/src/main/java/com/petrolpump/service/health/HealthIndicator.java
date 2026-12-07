package com.petrolpump.service.health;

/**
 * Checks one component (strategy pattern). The health service composes any number of them;
 * Phase 6A adds a database indicator without touching the service.
 *
 * <p>Implementations must be fast and must not throw for an unhealthy component - they return
 * {@link HealthCheckResult#down}. An exception is still handled by the service as DOWN.
 */
public interface HealthIndicator {

    String name();

    HealthCheckResult check();
}
