package com.petrolpump.controller.fuel;

import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.dto.fuel.FuelCategoryResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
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
import com.petrolpump.service.fuel.FuelCategoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FuelCategoryControllerTest {

    private static final AuthenticatedUser ADMIN = new AuthenticatedUser(7, "admin", Set.of(RoleCode.ADMIN));
    private static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    private static final FuelCategoryResponse PETROL = new FuelCategoryResponse(3, "PETROL", "Petrol", null,
            new BigDecimal("105.50"), true, Instant.parse("2026-11-30T04:30:00Z"), Instant.parse("2026-11-30T04:30:00Z"));

    private FuelCategoryService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(FuelCategoryService.class);
        Router.Builder builder = Router.builder();
        new FuelCategoryController(service).registerRoutes(builder);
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
    @DisplayName("routes carry the catalogue's permissions")
    void permissions() {
        assertEquals(Permission.FUEL_READ, permission(HttpMethod.GET, "/api/v1/fuel-categories"));
        assertEquals(Permission.FUEL_MANAGE, permission(HttpMethod.POST, "/api/v1/fuel-categories"));
        assertEquals(Permission.FUEL_READ, permission(HttpMethod.GET, "/api/v1/fuel-categories/3"));
        assertEquals(Permission.FUEL_MANAGE, permission(HttpMethod.PUT, "/api/v1/fuel-categories/3"));
        assertEquals(Permission.FUEL_MANAGE, permission(HttpMethod.PATCH, "/api/v1/fuel-categories/3/status"));
        assertEquals(Permission.FUEL_MANAGE, permission(HttpMethod.PATCH, "/api/v1/fuel-categories/3/price"));
        assertEquals(Permission.FUEL_PRICE_HISTORY_READ, permission(HttpMethod.GET, "/api/v1/fuel-categories/3/price-history"));
        assertEquals(Permission.FUEL_MANAGE, permission(HttpMethod.DELETE, "/api/v1/fuel-categories/3"));
    }

    @Test
    @DisplayName("create: 201 with Location; the decimal price arrives exactly")
    void create() {
        FuelCategoryRequests.Create request = new FuelCategoryRequests.Create("PETROL", "Petrol", null, new BigDecimal("105.50"));
        when(service.create(ADMIN, request, METADATA)).thenReturn(PETROL);

        ServerResponse response = call("POST", "/api/v1/fuel-categories",
                "{\"code\":\"PETROL\",\"name\":\"Petrol\",\"description\":null,\"pricePerLitre\":105.50}");

        assertEquals(201, response.status());
        assertEquals("/api/v1/fuel-categories/3", response.headers().get("Location"));
    }

    @Test
    @DisplayName("invalid bodies are 422 before the service: lower-case code, 3 decimals, missing reason")
    void validation() {
        assertEquals(422, call("POST", "/api/v1/fuel-categories",
                "{\"code\":\"petrol\",\"name\":\"Petrol\",\"description\":null,\"pricePerLitre\":105.5}").status());
        assertEquals(422, call("POST", "/api/v1/fuel-categories",
                "{\"code\":\"PETROL\",\"name\":\"Petrol\",\"description\":null,\"pricePerLitre\":105.555}").status());
        assertEquals(422, call("PATCH", "/api/v1/fuel-categories/3/price", "{\"pricePerLitre\":106,\"reason\":\"\"}").status());
        assertEquals(422, call("PATCH", "/api/v1/fuel-categories/3/status", "{\"active\":null}").status());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("?active must be true or false; delete is 204")
    void activeFilterAndDelete() {
        assertEquals(400, call("GET", "/api/v1/fuel-categories?active=yes", null).status());

        assertEquals(204, call("DELETE", "/api/v1/fuel-categories/3", null).status());
        verify(service).delete(ADMIN, 3, METADATA);
    }
}
