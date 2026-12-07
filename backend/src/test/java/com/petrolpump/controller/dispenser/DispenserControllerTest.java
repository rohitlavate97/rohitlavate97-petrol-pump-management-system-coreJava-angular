package com.petrolpump.controller.dispenser;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.dispenser.DispenserResponse;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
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
import com.petrolpump.validation.dispenser.DispenserValidators;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DispenserControllerTest {

    static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-03T04:30:00Z"), ZoneId.of("Asia/Kolkata"));
    static final DispenserResponse D1 = new DispenserResponse(4, "D1", "Front island", "Tokheim", "TK-100",
            LocalDate.of(2024, 5, 1), "ACTIVE", true, Instant.parse("2026-12-03T04:30:00Z"), Instant.parse("2026-12-03T04:30:00Z"));

    private DispenserService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(DispenserService.class);
        Router.Builder builder = Router.builder();
        new DispenserController(service, new DispenserValidators(CLOCK)).registerRoutes(builder);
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
    @DisplayName("reading needs DISPENSER_READ, changing DISPENSER_MANAGE, the status DISPENSER_STATUS")
    void permissions() {
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/dispensers"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/dispensers/4"));
        assertEquals(Permission.DISPENSER_MANAGE, permission(HttpMethod.POST, "/api/v1/dispensers"));
        assertEquals(Permission.DISPENSER_MANAGE, permission(HttpMethod.PUT, "/api/v1/dispensers/4"));
        assertEquals(Permission.DISPENSER_MANAGE, permission(HttpMethod.DELETE, "/api/v1/dispensers/4"));
        assertEquals(Permission.DISPENSER_STATUS, permission(HttpMethod.PATCH, "/api/v1/dispensers/4/status"));
    }

    @Test
    @DisplayName("create: 201 with Location; the ISO date arrives as a LocalDate")
    void create() {
        DispenserRequests.Create request = new DispenserRequests.Create("D1", "Front island", "Tokheim", "TK-100", LocalDate.of(2024, 5, 1));
        when(service.create(ADMIN, request, METADATA)).thenReturn(D1);

        ServerResponse response = call("POST", "/api/v1/dispensers", """
                {"code":"D1","name":"Front island","make":"Tokheim","serialNumber":"TK-100","installedOn":"2024-05-01"}""");

        assertEquals(201, response.status());
        assertEquals("/api/v1/dispensers/4", response.headers().get("Location"));
        assertSame(D1, data(response));
    }

    @Test
    @DisplayName("invalid bodies are 422 and malformed dates 400, before the service runs")
    void invalid() {
        assertEquals(422, call("POST", "/api/v1/dispensers", "{\"code\":\"d1\",\"name\":\"Front\"}").status());
        assertEquals(422, call("POST", "/api/v1/dispensers", "{\"code\":\"D1\",\"name\":\"Front\",\"installedOn\":\"2026-12-04\"}").status(),
                "tomorrow in the business time zone");
        assertEquals(400, call("POST", "/api/v1/dispensers", "{\"code\":\"D1\",\"name\":\"Front\",\"installedOn\":\"2026-02-30\"}").status());
        assertEquals(400, call("POST", "/api/v1/dispensers", "{\"code\":\"D1\",\"name\":\"Front\",\"colour\":\"red\"}").status(),
                "unknown fields are refused");
        assertEquals(422, call("PUT", "/api/v1/dispensers/4", "{\"code\":\"D1\",\"name\":\" \"}").status());
        assertEquals(422, call("PATCH", "/api/v1/dispensers/4/status", "{\"status\":\"BROKEN\"}").status());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("list passes the status, the search term and the default page sorted by code")
    void list() {
        PageRequest page = new PageRequest(0, 20, Sort.by(Sort.Order.asc("code")));
        when(service.list(DispenserStatus.MAINTENANCE, "island", page)).thenReturn(new Page<>(List.of(D1), page, 1));

        assertEquals(200, call("GET", "/api/v1/dispensers?status=maintenance&q=island", null).status());
        assertEquals(400, call("GET", "/api/v1/dispensers?sort=make,asc", null).status());
        assertEquals(400, call("GET", "/api/v1/dispensers?status=BROKEN", null).status());
    }

    @Test
    @DisplayName("get, update, status and delete reach the service with the path id")
    void others() {
        DispenserRequests.Update update = new DispenserRequests.Update("D1", "Rear", null, null, null);
        when(service.get(4)).thenReturn(D1);
        when(service.update(ADMIN, 4, update, METADATA)).thenReturn(D1);
        when(service.changeStatus(ADMIN, 4, DispenserStatus.INACTIVE, METADATA)).thenReturn(D1);

        assertSame(D1, data(call("GET", "/api/v1/dispensers/4", null)));
        assertSame(D1, data(call("PUT", "/api/v1/dispensers/4", "{\"code\":\"D1\",\"name\":\"Rear\"}")));
        assertSame(D1, data(call("PATCH", "/api/v1/dispensers/4/status", "{\"status\":\"INACTIVE\"}")));
        assertEquals(204, call("DELETE", "/api/v1/dispensers/4", null).status());
        verify(service).delete(ADMIN, 4, METADATA);
    }
}
