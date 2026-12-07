package com.petrolpump.controller.maintenance;

import com.petrolpump.dto.PageResponse;
import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceResponse;
import com.petrolpump.dto.maintenance.NozzleMaintenanceSummaryResponse;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.maintenance.NozzleMaintenanceRepository;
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
import com.petrolpump.service.maintenance.NozzleMaintenanceService;
import com.petrolpump.validation.maintenance.NozzleMaintenanceValidators;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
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

class NozzleMaintenanceControllerTest {

    static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "asha", Set.of(RoleCode.MANAGER));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");
    static final NozzleMaintenanceResponse M10 = new NozzleMaintenanceResponse(10, 1, "D1-N1", "REPAIR", "Fix seal",
            "IN_PROGRESS", NOW, null, null, null, null, null, "Ramesh", null, 5, null, null, NOW, NOW);

    private NozzleMaintenanceService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(NozzleMaintenanceService.class);
        Router.Builder builder = Router.builder();
        new NozzleMaintenanceController(service, new NozzleMaintenanceValidators(Clock.fixed(NOW, ZoneOffset.UTC)))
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
    @DisplayName("mutations require DISPENSER_STATUS and reads require DISPENSER_READ; literal /summary matches before /{id}")
    void permissionsAndRouting() {
        assertEquals(Permission.DISPENSER_STATUS, permission(HttpMethod.POST, "/api/v1/nozzles/1/maintenance"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/nozzles/1/maintenance"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/nozzles/1/maintenance/summary"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/nozzle-maintenance"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/nozzle-maintenance/summary"));
        assertEquals(Permission.DISPENSER_READ, permission(HttpMethod.GET, "/api/v1/nozzle-maintenance/10"));
        assertEquals(Permission.DISPENSER_STATUS, permission(HttpMethod.POST, "/api/v1/nozzle-maintenance/10/complete"));
        assertEquals(Permission.DISPENSER_STATUS, permission(HttpMethod.POST, "/api/v1/nozzle-maintenance/10/cancel"));
    }

    @Test
    @DisplayName("start, complete and cancel bind bodies and return 201 / 200")
    void lifecycle() {
        NozzleMaintenanceRequests.Start startReq = new NozzleMaintenanceRequests.Start("REPAIR", "Fix seal", null, "Ramesh");
        when(service.start(MANAGER, 1, startReq, METADATA)).thenReturn(M10);

        ServerResponse created = call("POST", "/api/v1/nozzles/1/maintenance",
                "{\"maintenanceType\":\"REPAIR\",\"description\":\"Fix seal\",\"performedBy\":\"Ramesh\"}");
        assertEquals(201, created.status());
        assertEquals("/api/v1/nozzle-maintenance/10", created.headers().get("Location"));
        assertSame(M10, data(created));

        NozzleMaintenanceRequests.Complete completeReq = new NozzleMaintenanceRequests.Complete(new BigDecimal("450.00"), null,
                null, "Done", true);
        when(service.complete(MANAGER, 10, completeReq, METADATA)).thenReturn(M10);
        assertSame(M10, data(call("POST", "/api/v1/nozzle-maintenance/10/complete",
                "{\"cost\":450.00,\"notes\":\"Done\",\"returnToService\":true}")));

        NozzleMaintenanceRequests.Cancel cancelReq = new NozzleMaintenanceRequests.Cancel("Wrong nozzle", true);
        when(service.cancel(MANAGER, 10, cancelReq, METADATA)).thenReturn(M10);
        assertSame(M10, data(call("POST", "/api/v1/nozzle-maintenance/10/cancel",
                "{\"reason\":\"Wrong nozzle\",\"returnToService\":true}")));
    }

    @Test
    @DisplayName("search and summary endpoints forward query filters")
    void queriesAndSummaries() {
        PageRequest pageRequest = new PageRequest(0, 20, NozzleMaintenanceRepository.SORT_FIELDS.defaultSort());
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 7);
        when(service.forNozzle(1, from, to, MaintenanceType.REPAIR, MaintenanceStatus.COMPLETED, pageRequest))
                .thenReturn(new Page<>(List.of(M10), pageRequest, 1));
        when(service.search(1L, 2L, from, to, null, MaintenanceStatus.IN_PROGRESS, pageRequest))
                .thenReturn(new Page<>(List.of(M10), pageRequest, 1));
        NozzleMaintenanceSummaryResponse summary = new NozzleMaintenanceSummaryResponse(1, "D1-N1", 2, 0, 0,
                Duration.ofMinutes(90), 90, new BigDecimal("750.00"));
        when(service.summarizeNozzle(1, from, to)).thenReturn(summary);
        when(service.summarizeAcrossNozzles(2L, from, to)).thenReturn(List.of(summary));

        assertEquals(1, ((PageResponse<?>) data(call("GET",
                "/api/v1/nozzles/1/maintenance?from=2026-12-01&to=2026-12-07&type=REPAIR&status=COMPLETED", null))).items().size());
        assertEquals(1, ((PageResponse<?>) data(call("GET",
                "/api/v1/nozzle-maintenance?nozzleId=1&dispenserId=2&from=2026-12-01&to=2026-12-07&status=IN_PROGRESS", null)))
                .items().size());
        assertSame(summary, data(call("GET", "/api/v1/nozzles/1/maintenance/summary?from=2026-12-01&to=2026-12-07", null)));
        assertEquals(List.of(summary), data(call("GET",
                "/api/v1/nozzle-maintenance/summary?dispenserId=2&from=2026-12-01&to=2026-12-07", null)));
    }

    @Test
    @DisplayName("invalid bodies and bad query parameters fail before the service runs")
    void validationErrors() {
        assertEquals(422, call("POST", "/api/v1/nozzles/1/maintenance",
                "{\"maintenanceType\":\"UNKNOWN\",\"description\":\"x\"}").status());
        assertEquals(400, call("GET", "/api/v1/nozzle-maintenance?from=bad-date", null).status());
        assertEquals(400, call("GET", "/api/v1/nozzle-maintenance?type=NOPE", null).status());
        verifyNoInteractions(service);
    }
}
