package com.petrolpump.service.health;

import com.petrolpump.dto.health.HealthResponse;

/**
 * Reports application health. An interface so the controller can be tested with a mock and the
 * implementation can change (e.g. add caching) without touching callers (dependency inversion).
 */
public interface HealthService {

    HealthResponse health();
}
