package com.petrolpump.controller.health;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.dto.health.HealthResponse;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.health.HealthService;

import java.util.Objects;
import java.util.stream.Collectors;

/**
 * {@code GET /api/v1/health}: public liveness and component health for load balancers,
 * Docker and monitoring.
 *
 * <ul>
 *   <li>UP: {@code 200} with status, identity, uptime and each component's status.</li>
 *   <li>DOWN: {@code 503 SERVICE_UNAVAILABLE} naming the failing components, so a load
 *       balancer stops routing traffic here.</li>
 * </ul>
 *
 * <p>Depends only on the {@link HealthService} interface (constructor injection), so it is
 * unit-tested with a mock.
 */
public final class HealthController implements Controller {

    public static final String PATH = AppConstants.API_BASE_PATH + "/health";

    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = Objects.requireNonNull(healthService, "healthService");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        // Public: load balancers and Docker probe it without credentials.
        routes.publicGet(PATH, this::health);
    }

    ServerResponse health(ServerRequest request) {
        HealthResponse health = healthService.health();
        if ("UP".equals(health.status())) {
            return ServerResponse.ok("Service is healthy", health);
        }
        String failing = health.components().stream()
                .filter(component -> !"UP".equals(component.status()))
                .map(HealthResponse.ComponentHealth::name)
                .collect(Collectors.joining(", "));
        return ServerResponse.error(503, "SERVICE_UNAVAILABLE", "Service is unhealthy: " + failing);
    }
}
