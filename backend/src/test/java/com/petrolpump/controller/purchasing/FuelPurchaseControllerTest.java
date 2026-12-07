package com.petrolpump.controller.purchasing;

import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.dto.purchasing.FuelPurchaseResponse;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.purchasing.FuelPurchaseRepository;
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
import com.petrolpump.service.purchasing.FuelPurchaseService;
import com.petrolpump.validation.purchasing.FuelPurchaseValidators;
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

class FuelPurchaseControllerTest {

    static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final Instant NOW = Instant.parse("2026-12-07T08:00:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 7);

    static final FuelPurchaseResponse SAMPLE = new FuelPurchaseResponse(
            1L, 2L, "IOCL", "Indian Oil", 10L, "PO-2026-0001", 1L, "PETROL", "Petrol",
            3L, "T1", "INV-2026-01", TODAY, new BigDecimal("4000.000"), new BigDecimal("95.00"),
            new BigDecimal("18.00"), new BigDecimal("380000.00"), new BigDecimal("68400.00"),
            new BigDecimal("448400.00"), "UNPAID", new BigDecimal("0.00"), null, null, null,
            NOW, 5L, null, 77L, new BigDecimal("9000.000"), NOW, NOW);

    private FuelPurchaseService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(FuelPurchaseService.class);
        Router.Builder builder = Router.builder();
        new FuelPurchaseController(service, new FuelPurchaseValidators(Clock.fixed(NOW, ZoneOffset.UTC)))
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
    @DisplayName("routes enforce PURCHASE_READ, PURCHASE_RECEIVE and PURCHASE_PAYMENT_MANAGE")
    void permissions() {
        assertEquals(Permission.PURCHASE_READ, permission(HttpMethod.GET, "/api/v1/fuel-purchases"));
        assertEquals(Permission.PURCHASE_RECEIVE, permission(HttpMethod.POST, "/api/v1/fuel-purchases"));
        assertEquals(Permission.PURCHASE_READ, permission(HttpMethod.GET, "/api/v1/fuel-purchases/1"));
        assertEquals(Permission.PURCHASE_PAYMENT_MANAGE,
                permission(HttpMethod.PATCH, "/api/v1/fuel-purchases/1/payment-status"));
    }

    @Test
    @DisplayName("receive, search, get and payment-status endpoints bind query params, JSON bodies and headers cleanly")
    void endpoints() {
        FuelPurchaseRequests.Receive req = new FuelPurchaseRequests.Receive(
                2L, 10L, null, 3L, "INV-2026-01", TODAY,
                new BigDecimal("4000"), new BigDecimal("95"), new BigDecimal("18"),
                null, null, null, null);
        when(service.receive(MANAGER, req, METADATA)).thenReturn(SAMPLE);

        ServerResponse created = call("POST", "/api/v1/fuel-purchases",
                "{\"supplierId\":2,\"purchaseOrderId\":10,\"tankId\":3,\"invoiceNumber\":\"INV-2026-01\","
                        + "\"invoiceDate\":\"2026-12-07\",\"quantityLitres\":4000,\"unitPrice\":95,\"taxRate\":18}");
        assertEquals(201, created.status());
        assertEquals("/api/v1/fuel-purchases/1", created.headers().get("Location"));
        assertSame(SAMPLE, data(created));

        when(service.get(1L)).thenReturn(SAMPLE);
        assertSame(SAMPLE, data(call("GET", "/api/v1/fuel-purchases/1", null)));

        PageRequest page = new PageRequest(0, 20, FuelPurchaseRepository.SORT_FIELDS.defaultSort());
        when(service.search(2L, 10L, 1L, 3L, PaymentStatus.UNPAID, TODAY, TODAY, "INV", page))
                .thenReturn(new Page<>(List.of(SAMPLE), page, 1));
        assertEquals(1, ((PageResponse<?>) data(call("GET",
                "/api/v1/fuel-purchases?supplierId=2&purchaseOrderId=10&fuelCategoryId=1&tankId=3"
                        + "&paymentStatus=UNPAID&from=2026-12-07&to=2026-12-07&q=INV", null))).items().size());

        when(service.updatePaymentStatus(MANAGER, 1L,
                new FuelPurchaseRequests.UpdatePaymentStatus("PAID", null, "UTR-55"), METADATA))
                .thenReturn(SAMPLE);
        assertSame(SAMPLE, data(call("PATCH", "/api/v1/fuel-purchases/1/payment-status",
                "{\"paymentStatus\":\"PAID\",\"paymentReference\":\"UTR-55\"}")));
    }

    @Test
    @DisplayName("rejects invalid payloads and malformed query params before invoking service")
    void invalidInputs() {
        assertEquals(422, call("POST", "/api/v1/fuel-purchases",
                "{\"supplierId\":2,\"tankId\":3,\"invoiceNumber\":\"   \",\"quantityLitres\":4000,\"unitPrice\":95}").status());
        assertEquals(422, call("PATCH", "/api/v1/fuel-purchases/1/payment-status",
                "{\"paymentStatus\":\"PARTIALLY_PAID\"}").status());
        assertEquals(400, call("GET", "/api/v1/fuel-purchases?from=not-a-date", null).status());
        assertEquals(400, call("GET", "/api/v1/fuel-purchases?paymentStatus=BOGUS", null).status());
        verifyNoInteractions(service);
    }
}
