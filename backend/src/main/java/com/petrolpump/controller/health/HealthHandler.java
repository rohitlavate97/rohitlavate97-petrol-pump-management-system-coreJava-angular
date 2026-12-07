package com.petrolpump.controller.health;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.constants.AppConstants;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.server.RequestHandler;
import com.petrolpump.util.JsonWriter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * {@code GET /api/v1/health} - liveness probe for load balancers, Docker and monitoring.
 *
 * <p>Public (no authentication) and cheap: it touches no database. A readiness check that
 * also verifies the database connection is added in Phase 6A. Method checks (405) and HEAD
 * support are handled by the router.
 *
 * <p>A {@link Clock} is injected instead of calling {@code Instant.now()} directly, so
 * tests can control time and assert an exact uptime.
 */
public final class HealthHandler implements RequestHandler {

    public static final String PATH = AppConstants.API_BASE_PATH + "/health";

    private final ApplicationInfo applicationInfo;
    private final Clock clock;
    private final Instant startedAt;

    public HealthHandler(ApplicationInfo applicationInfo, Clock clock) {
        this.applicationInfo = Objects.requireNonNull(applicationInfo, "applicationInfo");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.startedAt = clock.instant();
    }

    @Override
    public ServerResponse handle(ServerRequest request) {
        String data = JsonWriter.object()
                .string("status", "UP")
                .string("application", applicationInfo.name())
                .string("version", applicationInfo.version())
                .string("environment", applicationInfo.environment().name())
                .number("uptimeSeconds", Duration.between(startedAt, clock.instant()).toSeconds())
                .build();
        return ServerResponse.ok("Service is healthy", data);
    }
}
