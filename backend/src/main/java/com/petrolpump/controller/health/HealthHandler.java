package com.petrolpump.controller.health;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.server.HttpResponses;
import com.petrolpump.util.JsonWriter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * {@code GET /api/v1/health} - liveness probe for load balancers, Docker and monitoring.
 *
 * <p>Public (no authentication) and cheap: it touches no database. A readiness check that
 * also verifies the database connection is added in Phase 6A.
 *
 * <p>A {@link Clock} is injected instead of calling {@code Instant.now()} directly, so
 * tests can control time and assert an exact uptime.
 */
public final class HealthHandler implements HttpHandler {

    public static final String PATH = "/api/v1/health";

    private final ApplicationInfo applicationInfo;
    private final Clock clock;
    private final Instant startedAt;

    public HealthHandler(ApplicationInfo applicationInfo, Clock clock) {
        this.applicationInfo = Objects.requireNonNull(applicationInfo, "applicationInfo");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.startedAt = clock.instant();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            HttpResponses.sendError(exchange, 405, "METHOD_NOT_ALLOWED",
                    "Method " + exchange.getRequestMethod() + " is not allowed; use GET");
            return;
        }

        String data = JsonWriter.object()
                .string("status", "UP")
                .string("application", applicationInfo.name())
                .string("version", applicationInfo.version())
                .string("environment", applicationInfo.environment().name())
                .number("uptimeSeconds", Duration.between(startedAt, clock.instant()).toSeconds())
                .build();
        HttpResponses.sendSuccess(exchange, 200, "Service is healthy", data);
    }
}
