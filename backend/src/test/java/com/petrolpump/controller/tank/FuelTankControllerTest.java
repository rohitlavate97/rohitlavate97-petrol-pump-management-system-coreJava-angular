package com.petrolpump.controller.tank;

import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.FuelTankResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.TankStatus;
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
import com.petrolpump.service.tank.FuelTankService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FuelTankControllerTest {

    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    private static final FuelTankResponse T1 = new FuelTankResponse(4, "T1", 3, "PETROL", "Petrol", new BigDecimal("20000.000"),
            new BigDecimal("5000.000"), new BigDecimal("2000.000"), new BigDecimal("25.0"), false, "ACTIVE",
            Instant.parse("2026-11-30T04:30:00Z"), Instant.parse("2026-11-30T04:30:00Z"));

    private FuelTankService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(FuelTankService.class);
        Router.Builder builder = Router.builder();
        new FuelTankController(service).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router).routeMiddleware((request, next) -> {
            request.setAttribute(AuthenticationMiddleware.PRINCIPAL, ADMIN);
            return next.proceed(request);
        }).build();
    }

    private ServerResponse call(String method, String path, String body) {
        FakeHttpExchange exchange = body == null ? new FakeHttpExchange(method, path)
                : new FakeHttpExchange(method, path, body).withRequestHeader("Content-Type", "application/json");
        return pipeline.handle(new ServerRequest(exchange, 10_000));
    }

    private Permission permission(HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route().permission();
    }

    @Test
    @DisplayName("reads need TANK_READ, changes TANK_MANAGE")
    void permissions() {
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks"));
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/4"));
        assertEquals(Permission.TANK_MANAGE, permission(HttpMethod.POST, "/api/v1/fuel-tanks"));
        assertEquals(Permission.TANK_MANAGE, permission(HttpMethod.PUT, "/api/v1/fuel-tanks/4"));
        assertEquals(Permission.TANK_MANAGE, permission(HttpMethod.PATCH, "/api/v1/fuel-tanks/4/status"));
        assertEquals(Permission.TANK_MANAGE, permission(HttpMethod.DELETE, "/api/v1/fuel-tanks/4"));
    }

    @Test
    @DisplayName("create: 201 with Location; litres arrive exactly")
    void create() {
        FuelTankRequests.Create request = new FuelTankRequests.Create("T1", 3L, new BigDecimal("20000"), new BigDecimal("2000"),
                new BigDecimal("5000.5"));
        when(service.create(ADMIN, request, METADATA)).thenReturn(T1);

        ServerResponse response = call("POST", "/api/v1/fuel-tanks", "{\"tankNumber\":\"T1\",\"fuelCategoryId\":3,"
                + "\"capacityLitres\":20000,\"minThresholdLitres\":2000,\"openingStockLitres\":5000.5}");

        assertEquals(201, response.status());
        assertEquals("/api/v1/fuel-tanks/4", response.headers().get("Location"));
    }

    @Test
    @DisplayName("list passes typed filters; malformed ones are 400")
    void list() {
        PageRequest page = new PageRequest(0, 20, Sort.by(Sort.Order.asc("tankNumber")));
        when(service.list(TankStatus.ACTIVE, 3L, "t", page)).thenReturn(new Page<>(List.of(T1), page, 1));

        assertEquals(200, call("GET", "/api/v1/fuel-tanks?status=active&fuelCategoryId=3&q=t", null).status());
        assertEquals(400, call("GET", "/api/v1/fuel-tanks?fuelCategoryId=x", null).status());
        assertEquals(400, call("GET", "/api/v1/fuel-tanks?status=FULL", null).status());
    }

    @Test
    @DisplayName("invalid bodies are 422 before the service runs")
    void validation() {
        for (String body : new String[] {
                "{\"tankNumber\":\"t1\",\"fuelCategoryId\":3,\"capacityLitres\":1000,\"minThresholdLitres\":0,\"openingStockLitres\":null}",
                "{\"tankNumber\":\"T1\",\"fuelCategoryId\":3,\"capacityLitres\":1000.0001,\"minThresholdLitres\":0,\"openingStockLitres\":null}",
                "{\"tankNumber\":\"T1\",\"fuelCategoryId\":3,\"capacityLitres\":1000,\"minThresholdLitres\":-1,\"openingStockLitres\":null}",
                "{\"tankNumber\":\"T1\",\"fuelCategoryId\":null,\"capacityLitres\":1000,\"minThresholdLitres\":0,\"openingStockLitres\":null}"}) {
            assertEquals(422, call("POST", "/api/v1/fuel-tanks", body).status(), body);
        }
        assertEquals(422, call("PATCH", "/api/v1/fuel-tanks/4/status", "{\"status\":\"FULL\"}").status());
        verifyNoInteractions(service);
    }
}
