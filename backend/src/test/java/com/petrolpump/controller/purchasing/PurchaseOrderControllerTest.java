package com.petrolpump.controller.purchasing;

import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.purchasing.PurchaseOrderRepository;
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
import com.petrolpump.service.purchasing.PurchaseOrderService;
import com.petrolpump.validation.purchasing.PurchaseOrderValidators;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PurchaseOrderControllerTest {

    static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    static final PurchaseOrderResponse PO1 = new PurchaseOrderResponse(1, "PO-2026-0001", 1, "IOCL", "Indian Oil",
            TODAY, TODAY.plusDays(1), "DRAFT", new BigDecimal("475000.00"), BigDecimal.ZERO.setScale(2),
            new BigDecimal("475000.00"), null, 5, null, null, null,
            List.of(new PurchaseOrderResponse.ItemResponse(1L, 1, 1, "PETROL", "Petrol",
                    new BigDecimal("5000.000"), new BigDecimal("95.00"), BigDecimal.ZERO.setScale(2),
                    new BigDecimal("475000.00"), BigDecimal.ZERO.setScale(2), new BigDecimal("475000.00"))),
            NOW, NOW);

    private PurchaseOrderService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(PurchaseOrderService.class);
        Router.Builder builder = Router.builder();
        new PurchaseOrderController(service, new PurchaseOrderValidators(Clock.fixed(NOW, ZoneOffset.UTC)))
                .registerRoutes(builder);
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
    @DisplayName("routes enforce PURCHASE_READ and PURCHASE_ORDER_MANAGE")
    void permissions() {
        assertEquals(Permission.PURCHASE_READ, permission(HttpMethod.GET, "/api/v1/purchase-orders"));
        assertEquals(Permission.PURCHASE_ORDER_MANAGE, permission(HttpMethod.POST, "/api/v1/purchase-orders"));
        assertEquals(Permission.PURCHASE_READ, permission(HttpMethod.GET, "/api/v1/purchase-orders/1"));
        assertEquals(Permission.PURCHASE_ORDER_MANAGE, permission(HttpMethod.PUT, "/api/v1/purchase-orders/1"));
        assertEquals(Permission.PURCHASE_ORDER_MANAGE, permission(HttpMethod.PATCH, "/api/v1/purchase-orders/1/status"));
    }

    @Test
    @DisplayName("create, update, search and status endpoints bind and delegate cleanly")
    void endpoints() {
        PurchaseOrderRequests.Create req = new PurchaseOrderRequests.Create(null, 1L, TODAY, TODAY.plusDays(1), null,
                false, List.of(new PurchaseOrderRequests.Item(1L, new BigDecimal("5000"), new BigDecimal("95"), null)));
        when(service.create(MANAGER, req, METADATA)).thenReturn(PO1);

        ServerResponse created = call("POST", "/api/v1/purchase-orders",
                "{\"supplierId\":1,\"orderDate\":\"2026-12-07\",\"expectedDeliveryDate\":\"2026-12-08\","
                        + "\"submit\":false,\"items\":[{\"fuelCategoryId\":1,\"quantityLitres\":5000,\"unitPrice\":95}]}");
        assertEquals(201, created.status());
        assertEquals("/api/v1/purchase-orders/1", created.headers().get("Location"));
        assertSame(PO1, data(created));

        PageRequest page = new PageRequest(0, 20, PurchaseOrderRepository.SORT_FIELDS.defaultSort());
        when(service.search(1L, PurchaseOrderStatus.DRAFT, TODAY, TODAY, "PO-2026", page))
                .thenReturn(new Page<>(List.of(PO1), page, 1));
        assertEquals(1, ((PageResponse<?>) data(call("GET",
                "/api/v1/purchase-orders?supplierId=1&status=DRAFT&from=2026-12-07&to=2026-12-07&q=PO-2026", null)))
                .items().size());

        when(service.changeStatus(MANAGER, 1, new PurchaseOrderRequests.ChangeStatus("SUBMITTED", null), METADATA))
                .thenReturn(PO1);
        assertSame(PO1, data(call("PATCH", "/api/v1/purchase-orders/1/status", "{\"status\":\"SUBMITTED\"}")));
    }

    @Test
    @DisplayName("invalid item list or missing cancel reason returns 422 before service runs")
    void invalid() {
        assertEquals(422, call("POST", "/api/v1/purchase-orders", "{\"supplierId\":1,\"items\":[]}").status());
        assertEquals(422, call("PATCH", "/api/v1/purchase-orders/1/status", "{\"status\":\"CANCELLED\"}").status());
        assertEquals(400, call("GET", "/api/v1/purchase-orders?from=bad", null).status());
        verifyNoInteractions(service);
    }
}
