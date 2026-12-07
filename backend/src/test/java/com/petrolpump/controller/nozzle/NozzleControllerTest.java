package com.petrolpump.controller.nozzle;

import com.petrolpump.controller.dispenser.DispenserController;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.nozzle.NozzleResponse;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.nozzle.FuelNozzleRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.RequestPath;
import com.petrolpump.server.RouteMatch;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.dispenser.DispenserService;
import com.petrolpump.service.nozzle.NozzleService;
import com.petrolpump.validation.dispenser.DispenserValidators;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NozzleControllerTest {

    static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final Instant AT = Instant.parse("2026-12-04T04:30:00Z");
    static final NozzleResponse N1 = new NozzleResponse(8, "D1-N1", 4, "D1", 1, 2, "T1", 3, "PETROL", "Petrol",
            new BigDecimal("125430.500"), new BigDecimal("125430.500"), "ACTIVE", true, AT, AT);

    private NozzleService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(NozzleService.class);
        Router.Builder builder = Router.builder();
        new DispenserController(mock(DispenserService.class), new DispenserValidators(Clock.systemUTC())).registerRoutes(builder);
        new NozzleController(service).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router).routeMiddleware((request, next) -> {
            request.setAttribute(AuthenticationMiddleware.PRINCIPAL, ADMIN);
            return next.proceed(request);
        }).build();
    }

    ServerResponse call(String method, String path, String body) {
        FakeHttpExchange exchange = body == null ? new FakeHttpExchange(method, path)
                : new FakeHttpExchange(method, path, body).withRequestHeader("Content-Type", "application/json");
        return pipeline.handle(new ServerRequest(exchange, 10_000));
    }

    Permission permission(HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route().permission();
    }

    static Object data(ServerResponse response) {
        return ((ServerResponse.SuccessBody) response.body()).data();
    }

    @Test
    @DisplayName("nozzles use the dispenser permissions: read, manage, status")
    void permissions() {
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/dispensers/4/nozzles"));
        assertEquals(Permission.DISPENSER_MANAGE, permission(HttpMethod.POST, "/api/v1/dispensers/4/nozzles"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/nozzles"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/nozzles/8"));
        assertEquals(Permission.DISPENSER_MANAGE, permission(HttpMethod.PUT, "/api/v1/nozzles/8"));
        assertEquals(Permission.DISPENSER_STATUS, permission(HttpMethod.PATCH, "/api/v1/nozzles/8/status"));
        assertEquals(Permission.DISPENSER_MANAGE, permission(HttpMethod.DELETE, "/api/v1/nozzles/8"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/dispensers/4"), "dispenser routes unaffected");
    }

    @Test
    @DisplayName("fitting: 201 with Location under /nozzles; the reading arrives exactly")
    void create() {
        NozzleRequests.Create request = new NozzleRequests.Create(1, 2L, new BigDecimal("125430.5"));
        when(service.create(ADMIN, 4, request, METADATA)).thenReturn(N1);

        ServerResponse response = call("POST", "/api/v1/dispensers/4/nozzles",
                "{\"nozzleNumber\":1,\"tankId\":2,\"openingMeterReading\":125430.5}");

        assertEquals(201, response.status());
        assertEquals("/api/v1/nozzles/8", response.headers().get("Location"));
        assertSame(N1, data(response));
    }

    @Test
    @DisplayName("invalid bodies are 422, malformed ones 400, before the service runs")
    void invalid() {
        assertEquals(422, call("POST", "/api/v1/dispensers/4/nozzles", "{\"nozzleNumber\":0,\"tankId\":2}").status());
        assertEquals(422, call("POST", "/api/v1/dispensers/4/nozzles", "{\"nozzleNumber\":1}").status());
        assertEquals(422, call("POST", "/api/v1/dispensers/4/nozzles",
                "{\"nozzleNumber\":1,\"tankId\":2,\"openingMeterReading\":-1}").status());
        assertEquals(400, call("POST", "/api/v1/dispensers/4/nozzles", "{\"nozzleNumber\":\"one\",\"tankId\":2}").status());
        assertEquals(422, call("PUT", "/api/v1/nozzles/8", "{\"nozzleNumber\":1}").status());
        assertEquals(422, call("PATCH", "/api/v1/nozzles/8/status", "{\"status\":\"BROKEN\"}").status());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("lists: per dispenser, and searched by dispenser, tank and status with the default grouping")
    void lists() {
        PageRequest page = new PageRequest(0, 20, FuelNozzleRepository.SORT_FIELDS.defaultSort());
        when(service.listForDispenser(4)).thenReturn(List.of(N1));
        when(service.search(4L, 2L, NozzleStatus.ACTIVE, page)).thenReturn(new Page<>(List.of(N1), page, 1));

        assertEquals(List.of(N1), data(call("GET", "/api/v1/dispensers/4/nozzles", null)));
        assertEquals(200, call("GET", "/api/v1/nozzles?dispenserId=4&tankId=2&status=active", null).status());
        assertEquals(400, call("GET", "/api/v1/nozzles?tankId=x", null).status());
    }

    @Test
    @DisplayName("get, update, status and delete reach the service with the path id")
    void others() {
        when(service.get(8)).thenReturn(N1);
        when(service.update(ADMIN, 8, new NozzleRequests.Update(2, 5L), METADATA)).thenReturn(N1);
        when(service.changeStatus(ADMIN, 8, NozzleStatus.MAINTENANCE, METADATA)).thenReturn(N1);

        assertSame(N1, data(call("GET", "/api/v1/nozzles/8", null)));
        assertSame(N1, data(call("PUT", "/api/v1/nozzles/8", "{\"nozzleNumber\":2,\"tankId\":5}")));
        assertSame(N1, data(call("PATCH", "/api/v1/nozzles/8/status", "{\"status\":\"MAINTENANCE\"}")));
        assertEquals(204, call("DELETE", "/api/v1/nozzles/8", null).status());
        verify(service).delete(ADMIN, 8, METADATA);
    }
}
