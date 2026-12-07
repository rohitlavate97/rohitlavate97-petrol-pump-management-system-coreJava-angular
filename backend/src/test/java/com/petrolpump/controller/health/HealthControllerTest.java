package com.petrolpump.controller.health;

import com.petrolpump.dto.health.HealthResponse;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.RequestPath;
import com.petrolpump.server.RouteMatch;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.health.HealthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** The controller is tested against a mocked service: no server, no indicators. */
class HealthControllerTest {

    private HealthService service;
    private HealthController controller;

    @BeforeEach
    void setUp() {
        service = mock(HealthService.class);
        controller = new HealthController(service);
    }

    private static ServerRequest get() {
        return new ServerRequest(new FakeHttpExchange("GET", HealthController.PATH), 1024);
    }

    private static HealthResponse health(String status, List<HealthResponse.ComponentHealth> components) {
        return new HealthResponse(status, "PPMS", "0.1.0", "TEST", 42, components);
    }

    @Test
    @DisplayName("registers GET /api/v1/health")
    void registersRoute() {
        Router.Builder builder = Router.builder();
        controller.registerRoutes(builder);

        assertInstanceOf(RouteMatch.Found.class,
                builder.build().resolve(HttpMethod.GET, RequestPath.segments("/api/v1/health")));
    }

    @Test
    @DisplayName("UP: 200 with the service's health as data")
    void up() {
        HealthResponse up = health("UP", List.of(new HealthResponse.ComponentHealth("diskSpace", "UP", "900 MB free")));
        when(service.health()).thenReturn(up);

        ServerResponse response = controller.health(get());

        assertEquals(200, response.status());
        assertSame(up, assertInstanceOf(ServerResponse.SuccessBody.class, response.body()).data());
        verify(service).health();
        verifyNoMoreInteractions(service);
    }

    @Test
    @DisplayName("DOWN: 503 naming only the failing components")
    void down() {
        when(service.health()).thenReturn(health("DOWN", List.of(
                new HealthResponse.ComponentHealth("diskSpace", "UP", null),
                new HealthResponse.ComponentHealth("database", "DOWN", "Connection refused"))));

        ServerResponse response = controller.health(get());

        assertEquals(503, response.status());
        ServerResponse.ErrorBody body = assertInstanceOf(ServerResponse.ErrorBody.class, response.body());
        assertEquals("SERVICE_UNAVAILABLE", body.code());
        assertEquals("Service is unhealthy: database", body.message());
    }
}
