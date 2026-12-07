package com.petrolpump.controller.purchasing;

import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.dto.purchasing.SupplierResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.purchasing.SupplierRepository;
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
import com.petrolpump.service.purchasing.SupplierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SupplierControllerTest {

    static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");
    static final SupplierResponse IOCL = new SupplierResponse(1, "IOCL", "Indian Oil", "27AAPFU0939F1ZV",
            "Amit", "9876543210", "amit@iocl.in", "Mumbai", "ACTIVE", NOW, NOW);

    private SupplierService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(SupplierService.class);
        Router.Builder builder = Router.builder();
        new SupplierController(service).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router).routeMiddleware((request, next) -> {
            request.setAttribute(AuthenticationMiddleware.PRINCIPAL, MANAGER);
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

    private static Object data(ServerResponse response) {
        return ((ServerResponse.SuccessBody) response.body()).data();
    }

    @Test
    @DisplayName("routes enforce SUPPLIER_READ and SUPPLIER_MANAGE")
    void permissions() {
        assertEquals(Permission.SUPPLIER_READ, permission(HttpMethod.GET, "/api/v1/suppliers"));
        assertEquals(Permission.SUPPLIER_MANAGE, permission(HttpMethod.POST, "/api/v1/suppliers"));
        assertEquals(Permission.SUPPLIER_READ, permission(HttpMethod.GET, "/api/v1/suppliers/1"));
        assertEquals(Permission.SUPPLIER_MANAGE, permission(HttpMethod.PUT, "/api/v1/suppliers/1"));
        assertEquals(Permission.SUPPLIER_MANAGE, permission(HttpMethod.PATCH, "/api/v1/suppliers/1/status"));
        assertEquals(Permission.SUPPLIER_MANAGE, permission(HttpMethod.DELETE, "/api/v1/suppliers/1"));
    }

    @Test
    @DisplayName("CRUD and status endpoints delegate to service and return 201 / 200 / 204")
    void endpoints() {
        SupplierRequests.Create createReq = new SupplierRequests.Create("IOCL", "Indian Oil", "27AAPFU0939F1ZV",
                "Amit", "9876543210", "amit@iocl.in", "Mumbai");
        when(service.create(MANAGER, createReq, METADATA)).thenReturn(IOCL);

        ServerResponse created = call("POST", "/api/v1/suppliers",
                "{\"code\":\"IOCL\",\"name\":\"Indian Oil\",\"gstin\":\"27AAPFU0939F1ZV\",\"contactPerson\":\"Amit\","
                        + "\"phone\":\"9876543210\",\"email\":\"amit@iocl.in\",\"address\":\"Mumbai\"}");
        assertEquals(201, created.status());
        assertEquals("/api/v1/suppliers/1", created.headers().get("Location"));
        assertSame(IOCL, data(created));

        PageRequest page = new PageRequest(0, 20, SupplierRepository.SORT_FIELDS.defaultSort());
        when(service.list(SupplierStatus.ACTIVE, "oil", page)).thenReturn(new Page<>(List.of(IOCL), page, 1));
        assertEquals(1, ((PageResponse<?>) data(call("GET", "/api/v1/suppliers?status=ACTIVE&q=oil", null))).items().size());

        when(service.changeStatus(MANAGER, 1, SupplierStatus.INACTIVE, METADATA)).thenReturn(IOCL);
        assertSame(IOCL, data(call("PATCH", "/api/v1/suppliers/1/status", "{\"status\":\"INACTIVE\"}")));

        assertEquals(204, call("DELETE", "/api/v1/suppliers/1", null).status());
        verify(service).delete(MANAGER, 1, METADATA);
    }

    @Test
    @DisplayName("invalid payloads fail with 422 before reaching service")
    void invalid() {
        assertEquals(422, call("POST", "/api/v1/suppliers", "{\"code\":\"bad\",\"name\":\"X\"}").status());
        verifyNoInteractions(service);
    }
}
