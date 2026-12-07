package com.petrolpump.controller.sale;

import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.sale.DailySalesSummaryResponse;
import com.petrolpump.dto.sale.SaleReceiptResponse;
import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.sale.SaleRepository;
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
import com.petrolpump.service.sale.SaleService;
import com.petrolpump.validation.sale.SaleValidators;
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

class SaleControllerTest {

    static final AuthenticatedUser ATTENDANT = new AuthenticatedUser(5, "ravi", Set.of(RoleCode.EMPLOYEE));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final Instant NOW = Instant.parse("2026-12-08T04:30:00Z");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    static final SaleResponse SAMPLE = new SaleResponse(
            1L, "SALE-2026-000001", "COMPLETED", NOW, TODAY, 1L, "Morning", null, null, null, null, 5L,
            new BigDecimal("1055.00"),
            List.of(new SaleResponse.ItemResponse(1L, 1, 2L, "D1-N1", 3L, "T1", 1L, "PETROL", "Petrol",
                    new BigDecimal("10.000"), new BigDecimal("105.50"), new BigDecimal("1055.00"))),
            List.of(new SaleResponse.PaymentResponse(1L, 1, "CASH", new BigDecimal("1055.00"), null, NOW)),
            null, null, null, NOW, NOW);

    private SaleService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(SaleService.class);
        Router.Builder builder = Router.builder();
        new SaleController(service, new SaleValidators(Clock.fixed(NOW, ZoneOffset.UTC))).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router).routeMiddleware((request, next) -> {
            request.setAttribute(AuthenticationMiddleware.PRINCIPAL, ATTENDANT);
            return next.proceed(request);
        }).build();
    }

    private ServerResponse call(String method, String path, String body, String idempotencyKey) {
        FakeHttpExchange exchange = body == null ? new FakeHttpExchange(method, path)
                : new FakeHttpExchange(method, path, body).withRequestHeader("Content-Type", "application/json");
        if (idempotencyKey != null) {
            exchange.withRequestHeader("Idempotency-Key", idempotencyKey);
        }
        return pipeline.handle(new ServerRequest(exchange, 10_000));
    }

    private Permission permission(HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route().permission();
    }

    private static Object data(ServerResponse response) {
        return ((ServerResponse.SuccessBody) response.body()).data();
    }

    @Test
    @DisplayName("routes enforce SALE_RECORD, SALE_READ, SALE_READ_ALL and SALE_CANCEL")
    void permissions() {
        assertEquals(Permission.SALE_RECORD, permission(HttpMethod.POST, "/api/v1/sales"));
        assertEquals(Permission.SALE_READ, permission(HttpMethod.GET, "/api/v1/sales"));
        assertEquals(Permission.SALE_READ_ALL, permission(HttpMethod.GET, "/api/v1/sales/daily-summary"));
        assertEquals(Permission.SALE_READ, permission(HttpMethod.GET, "/api/v1/sales/1"));
        assertEquals(Permission.SALE_READ, permission(HttpMethod.GET, "/api/v1/sales/1/receipt"));
        assertEquals(Permission.SALE_CANCEL, permission(HttpMethod.POST, "/api/v1/sales/1/cancel"));
    }

    @Test
    @DisplayName("binds idempotency replay (201 vs 200), filters, receipt, summary and cancel endpoints")
    void endpoints() {
        SaleRequests.Create req = new SaleRequests.Create(null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(2L, new BigDecimal("10"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("1055"), null)));
        when(service.record(ATTENDANT, "k-1", req, METADATA))
                .thenReturn(new SaleService.RecordOutcome(SAMPLE, false))
                .thenReturn(new SaleService.RecordOutcome(SAMPLE, true));

        String json = "{\"shiftId\":1,\"businessDate\":\"2026-12-08\","
                + "\"items\":[{\"nozzleId\":2,\"quantityLitres\":10}],"
                + "\"payments\":[{\"method\":\"CASH\",\"amount\":1055}]}";
        ServerResponse first = call("POST", "/api/v1/sales", json, "k-1");
        assertEquals(201, first.status());
        assertEquals("/api/v1/sales/1", first.headers().get("Location"));
        assertSame(SAMPLE, data(first));

        ServerResponse replay = call("POST", "/api/v1/sales", json, "k-1");
        assertEquals(200, replay.status());
        assertEquals("/api/v1/sales/1", replay.headers().get("Location"));
        assertSame(SAMPLE, data(replay));

        PageRequest page = new PageRequest(0, 20, SaleRepository.SORT_FIELDS.defaultSort());
        when(service.search(ATTENDANT, 9L, 1L, 1L, SaleStatus.COMPLETED, TODAY, TODAY, "SALE", page))
                .thenReturn(new Page<>(List.of(SAMPLE), page, 1));
        assertEquals(1, ((PageResponse<?>) data(call("GET",
                "/api/v1/sales?customerId=9&shiftId=1&fuelCategoryId=1&status=COMPLETED&from=2026-12-08&to=2026-12-08&q=SALE",
                null, null))).items().size());

        when(service.get(ATTENDANT, 1L)).thenReturn(SAMPLE);
        assertSame(SAMPLE, data(call("GET", "/api/v1/sales/1", null, null)));

        SaleReceiptResponse receipt = new SaleReceiptResponse(1L, "SALE-2026-000001", "COMPLETED", "Apex",
                NOW, TODAY, "Morning", "Ravi", null, null, null, SAMPLE.items(), SAMPLE.payments(),
                SAMPLE.totalAmount(), null, "RECEIPT");
        when(service.receipt(ATTENDANT, 1L)).thenReturn(receipt);
        assertSame(receipt, data(call("GET", "/api/v1/sales/1/receipt", null, null)));

        DailySalesSummaryResponse summary = new DailySalesSummaryResponse(TODAY, 1, 0,
                new BigDecimal("10.000"), new BigDecimal("1055.00"), List.of(), List.of());
        when(service.dailySummary(TODAY)).thenReturn(summary);
        assertSame(summary, data(call("GET", "/api/v1/sales/daily-summary?date=2026-12-08", null, null)));

        when(service.cancel(ATTENDANT, 1L, new SaleRequests.Cancel("Pump fault"), METADATA)).thenReturn(SAMPLE);
        assertSame(SAMPLE, data(call("POST", "/api/v1/sales/1/cancel", "{\"reason\":\"Pump fault\"}", null)));
    }

    @Test
    @DisplayName("rejects invalid payloads and malformed query params before calling service")
    void invalidInputs() {
        assertEquals(422, call("POST", "/api/v1/sales",
                "{\"items\":[],\"payments\":[{\"method\":\"UPI\",\"amount\":100}]}", null).status());
        assertEquals(422, call("POST", "/api/v1/sales/1/cancel", "{\"reason\":\"no\"}", null).status());
        assertEquals(400, call("GET", "/api/v1/sales/daily-summary?date=bad", null, null).status());
        assertEquals(400, call("GET", "/api/v1/sales?status=BOGUS", null, null).status());
        verifyNoInteractions(service);
    }
}
