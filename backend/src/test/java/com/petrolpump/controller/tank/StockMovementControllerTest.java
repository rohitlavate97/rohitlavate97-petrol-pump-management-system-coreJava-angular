package com.petrolpump.controller.tank;

import com.petrolpump.dto.tank.FuelTankResponse;
import com.petrolpump.dto.tank.LowStockTankResponse;
import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.dto.tank.StockMovementResponse;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.tank.StockLedgerRepository;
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
import com.petrolpump.service.tank.StockMovementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StockMovementControllerTest {

    static final AuthenticatedUser MANAGER = new AuthenticatedUser(9, "asha.k", Set.of(RoleCode.MANAGER));
    static final StockMovementResponse LOSS = new StockMovementResponse(12, 4, "ADJUSTMENT_LOSS", new BigDecimal("-12.500"),
            new BigDecimal("4987.500"), "Evaporation loss", 9L, Instant.parse("2026-11-30T04:30:00Z"));

    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final FuelTankResponse T1 = new FuelTankResponse(4, "T1", 3, "PETROL", "Petrol", new BigDecimal("20000.000"),
            new BigDecimal("4987.500"), new BigDecimal("2000.000"), new BigDecimal("24.9"), false, "ACTIVE",
            Instant.parse("2026-11-30T04:30:00Z"), Instant.parse("2026-11-30T04:30:00Z"));

    private StockMovementService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(StockMovementService.class);
        Router.Builder builder = Router.builder();
        new FuelTankController(mock(com.petrolpump.service.tank.FuelTankService.class)).registerRoutes(builder);
        new StockMovementController(service).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router).routeMiddleware((request, next) -> {
            request.setAttribute(AuthenticationMiddleware.PRINCIPAL, MANAGER);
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

    @Test
    @DisplayName("the ledger is read with TANK_READ; adjusting needs STOCK_ADJUST")
    void permissions() {
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/4/stock-movements"));
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/4/stock-movements/12"));
        assertEquals(Permission.STOCK_ADJUST, permission(HttpMethod.POST, "/api/v1/fuel-tanks/4/stock-adjustments"));
    }

    @Test
    @DisplayName("adjust: 201 with Location of the new ledger row; the quantity arrives exactly")
    void adjust() {
        StockMovementRequests.Adjust request = new StockMovementRequests.Adjust("LOSS", new BigDecimal("12.5"), "Evaporation loss");
        when(service.adjust(MANAGER, 4, request, METADATA)).thenReturn(new StockAdjustmentResponse(LOSS, T1));

        ServerResponse response = call("POST", "/api/v1/fuel-tanks/4/stock-adjustments",
                "{\"direction\":\"LOSS\",\"quantityLitres\":12.5,\"reason\":\"Evaporation loss\"}");

        assertEquals(201, response.status());
        assertEquals("/api/v1/fuel-tanks/4/stock-movements/12", response.headers().get("Location"));
    }

    @Test
    @DisplayName("invalid adjustments are 422 before the service runs")
    void adjustValidation() {
        for (String body : new String[] {
                "{\"direction\":\"loss\",\"quantityLitres\":1,\"reason\":\"Evaporation\"}",
                "{\"direction\":\"SALE\",\"quantityLitres\":1,\"reason\":\"Evaporation\"}",
                "{\"direction\":null,\"quantityLitres\":1,\"reason\":\"Evaporation\"}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":0,\"reason\":\"Evaporation\"}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":-5,\"reason\":\"Evaporation\"}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":1.0001,\"reason\":\"Evaporation\"}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":null,\"reason\":\"Evaporation\"}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":1,\"reason\":null}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":1,\"reason\":\"   \"}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":1,\"reason\":\"  ok  \"}",
                "{\"direction\":\"LOSS\",\"quantityLitres\":1,\"reason\":\"" + "x".repeat(256) + "\"}"}) {
            assertEquals(422, call("POST", "/api/v1/fuel-tanks/4/stock-adjustments", body).status(), body);
        }
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("list passes the days, the type and the default newest-first page to the service")
    void list() {
        PageRequest page = new PageRequest(0, 20, StockLedgerRepository.SORT_FIELDS.defaultSort());
        Page<StockMovementResponse> result = new Page<>(List.of(LOSS), page, 1);
        when(service.movements(4, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), StockMovementType.ADJUSTMENT_LOSS, page))
                .thenReturn(result);

        ServerResponse response = call("GET", "/api/v1/fuel-tanks/4/stock-movements?from=2026-11-01&to=2026-11-30&type=adjustment_loss", null);

        assertEquals(200, response.status());
    }

    @Test
    @DisplayName("a requested sort is resolved against the ledger's fields")
    void sorted() {
        PageRequest page = new PageRequest(1, 5, Sort.by(Sort.Order.asc("createdAt")));
        when(service.movements(4, null, null, null, page)).thenReturn(new Page<>(List.of(), page, 0));

        assertEquals(200, call("GET", "/api/v1/fuel-tanks/4/stock-movements?page=1&size=5&sort=createdAt,asc", null).status());
        assertEquals(400, call("GET", "/api/v1/fuel-tanks/4/stock-movements?sort=quantityLitres,asc", null).status());
    }

    @Test
    @DisplayName("malformed dates, types and ids are 400 before the service runs")
    void badParameters() {
        for (String query : new String[] {"from=30-11-2026", "to=2026-02-30", "type=UNKNOWN", "from=yesterday"}) {
            assertEquals(400, call("GET", "/api/v1/fuel-tanks/4/stock-movements?" + query, null).status(), query);
        }
        assertEquals(400, call("GET", "/api/v1/fuel-tanks/4/stock-movements/abc", null).status());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("one movement by tank and id")
    void single() {
        when(service.movement(4, 12)).thenReturn(LOSS);

        ServerResponse response = call("GET", "/api/v1/fuel-tanks/4/stock-movements/12", null);

        assertEquals(200, response.status());
        assertSame(LOSS, ((ServerResponse.SuccessBody) response.body()).data());
    }

    @Test
    @DisplayName("/fuel-tanks/low-stock is its own route (TANK_READ), not a tank called 'low-stock'; limit defaults to 20")
    void lowStock() {
        LowStockTankResponse low = new LowStockTankResponse(4, "T1", 3, "PETROL", "Petrol", new BigDecimal("250.000"),
                new BigDecimal("5000.000"), new BigDecimal("20000.000"), new BigDecimal("4750.000"), new BigDecimal("19750.000"),
                new BigDecimal("5.0"), new BigDecimal("1.3"));
        when(service.lowStock(20)).thenReturn(List.of(low));
        when(service.lowStock(3)).thenReturn(List.of());

        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/low-stock"));
        ServerResponse response = call("GET", "/api/v1/fuel-tanks/low-stock", null);
        assertEquals(200, response.status());
        assertEquals(List.of(low), ((ServerResponse.SuccessBody) response.body()).data());
        assertEquals(List.of(), ((ServerResponse.SuccessBody) call("GET", "/api/v1/fuel-tanks/low-stock?limit=3", null).body()).data());
    }

    @Test
    @DisplayName("a limit outside 1-100 or not a number is a 400")
    void lowStockLimit() {
        for (String limit : new String[] {"0", "101", "-1", "ten", "2.5"}) {
            assertEquals(400, call("GET", "/api/v1/fuel-tanks/low-stock?limit=" + limit, null).status(), limit);
        }
        verifyNoInteractions(service);
    }
}
