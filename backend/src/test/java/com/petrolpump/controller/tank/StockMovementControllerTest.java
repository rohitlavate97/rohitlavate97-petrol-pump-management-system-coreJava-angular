package com.petrolpump.controller.tank;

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
    @DisplayName("the ledger is read with TANK_READ")
    void permissions() {
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/4/stock-movements"));
        assertEquals(Permission.TANK_READ, permission(HttpMethod.GET, "/api/v1/fuel-tanks/4/stock-movements/12"));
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
        for (String query : new String[] {"from=30-11-2026", "to=2026-02-30", "type=SALE", "from=yesterday"}) {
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
}
