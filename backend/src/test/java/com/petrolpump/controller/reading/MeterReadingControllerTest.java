package com.petrolpump.controller.reading;

import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.reading.MeterReadingRepository;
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
import com.petrolpump.service.reading.MeterReadingService;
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

class MeterReadingControllerTest {

    static final AuthenticatedUser ATTENDANT = new AuthenticatedUser(21, "ravi", Set.of(RoleCode.EMPLOYEE));
    static final RequestMetadata METADATA = new RequestMetadata(null, "127.0.0.1", null);
    static final LocalDate DAY = LocalDate.of(2026, 12, 4);
    static final Instant AT = Instant.parse("2026-12-04T04:30:00Z");
    static final MeterReadingResponse R7 = new MeterReadingResponse(7, 1, "D1-N1", 1, "Morning", DAY, "OPEN",
            new BigDecimal("1000.000"), new BigDecimal("1000.000"), null, new BigDecimal("0.000"), null, 21, AT, null, null);

    private MeterReadingService service;
    private Router router;
    private HttpPipeline pipeline;

    @BeforeEach
    void setUp() {
        service = mock(MeterReadingService.class);
        Router.Builder builder = Router.builder();
        new MeterReadingController(service).registerRoutes(builder);
        router = builder.build();
        pipeline = HttpPipeline.builder(router).routeMiddleware((request, next) -> {
            request.setAttribute(AuthenticationMiddleware.PRINCIPAL, ATTENDANT);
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
    @DisplayName("recording needs RECORD, reading READ, corrections and the discrepancy report REVIEW")
    void permissions() {
        assertEquals(Permission.METER_READING_READ, permission(HttpMethod.GET, "/api/v1/shifts"));
        assertEquals(Permission.METER_READING_RECORD, permission(HttpMethod.POST, "/api/v1/nozzles/1/meter-readings"));
        assertEquals(Permission.METER_READING_READ, permission(HttpMethod.GET, "/api/v1/nozzles/1/meter-readings"));
        assertEquals(Permission.METER_READING_READ, permission(HttpMethod.GET, "/api/v1/meter-readings"));
        assertEquals(Permission.METER_READING_REVIEW, permission(HttpMethod.GET, "/api/v1/meter-readings/discrepancies"));
        assertEquals(Permission.METER_READING_READ, permission(HttpMethod.GET, "/api/v1/meter-readings/7"));
        assertEquals(Permission.METER_READING_RECORD, permission(HttpMethod.POST, "/api/v1/meter-readings/7/close"));
        assertEquals(Permission.METER_READING_REVIEW, permission(HttpMethod.PATCH, "/api/v1/meter-readings/7"));
    }

    @Test
    @DisplayName("open: 201 with Location; the day is optional and the reading exact")
    void open() {
        MeterReadingRequests.Open request = new MeterReadingRequests.Open(1L, null, new BigDecimal("1000.5"));
        when(service.open(ATTENDANT, 1, request, METADATA)).thenReturn(R7);

        ServerResponse response = call("POST", "/api/v1/nozzles/1/meter-readings", "{\"shiftId\":1,\"openingReading\":1000.5}");

        assertEquals(201, response.status());
        assertEquals("/api/v1/meter-readings/7", response.headers().get("Location"));
        assertSame(R7, data(response));
    }

    @Test
    @DisplayName("close and correct reach the service; invalid bodies are 422 first")
    void closeAndCorrect() {
        when(service.close(ATTENDANT, 7, new MeterReadingRequests.Close(new BigDecimal("1450.125")), METADATA)).thenReturn(R7);
        when(service.correct(ATTENDANT, 7, new MeterReadingRequests.Correct(null, new BigDecimal("1450"), "Typo"), METADATA))
                .thenReturn(R7);

        assertSame(R7, data(call("POST", "/api/v1/meter-readings/7/close", "{\"closingReading\":1450.125}")));
        assertSame(R7, data(call("PATCH", "/api/v1/meter-readings/7", "{\"closingReading\":1450,\"reason\":\"Typo\"}")));
    }

    @Test
    @DisplayName("invalid bodies are 422 and malformed ones 400 before the service runs")
    void invalid() {
        assertEquals(422, call("POST", "/api/v1/nozzles/1/meter-readings", "{\"openingReading\":1000}").status());
        assertEquals(400, call("POST", "/api/v1/nozzles/1/meter-readings", "{\"shiftId\":1,\"readingDate\":\"04-12-2026\","
                + "\"openingReading\":1000}").status());
        assertEquals(422, call("POST", "/api/v1/meter-readings/7/close", "{}").status());
        assertEquals(422, call("PATCH", "/api/v1/meter-readings/7", "{\"reason\":\"Typo\"}").status());
        assertEquals(422, call("PATCH", "/api/v1/meter-readings/7", "{\"closingReading\":1,\"reason\":\"x\"}").status());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("lists pass days, filters and the newest-first page; the discrepancy route isn't taken for an id")
    void lists() {
        PageRequest page = new PageRequest(0, 20, MeterReadingRepository.SORT_FIELDS.defaultSort());
        Page<MeterReadingResponse> result = new Page<>(List.of(R7), page, 1);
        when(service.search(1L, 2L, DAY, DAY, MeterReadingStatus.OPEN, page)).thenReturn(result);
        when(service.forNozzle(1, DAY.minusDays(7), null, page)).thenReturn(result);
        when(service.discrepancies(null, DAY, page)).thenReturn(result);
        when(service.get(7)).thenReturn(R7);

        assertEquals(200, call("GET", "/api/v1/meter-readings?nozzleId=1&shiftId=2&from=2026-12-04&to=2026-12-04&status=open", null)
                .status());
        assertEquals(200, call("GET", "/api/v1/nozzles/1/meter-readings?from=2026-11-27", null).status());
        assertEquals(200, call("GET", "/api/v1/meter-readings/discrepancies?to=2026-12-04", null).status());
        assertSame(R7, data(call("GET", "/api/v1/meter-readings/7", null)));
        assertEquals(400, call("GET", "/api/v1/meter-readings?status=PENDING", null).status());
    }
}
