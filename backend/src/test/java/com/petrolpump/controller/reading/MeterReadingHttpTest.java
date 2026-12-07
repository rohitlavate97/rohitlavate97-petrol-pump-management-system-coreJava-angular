package com.petrolpump.controller.reading;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.reading.InMemoryMeterReadingRepository;
import com.petrolpump.repository.reading.InMemoryShiftRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.reading.DefaultMeterReadingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A shift's meter readings over HTTP, with authentication and authorization. */
class MeterReadingHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private HttpServerApplication app;
    private JwtService jwt;
    private String yesterday;

    @BeforeEach
    void setUp() throws Exception {
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        yesterday = LocalDate.now(clock).minusDays(1).toString();   // any shift of yesterday has started
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);
        InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(clock);
        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock);
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        long d1 = dispensers.save(new Dispenser("D1", "Front", null, null, null)).id();
        long t1 = tanks.save(new FuelTank("T1", petrol, new BigDecimal("20000"), new BigDecimal("2000"))).id();
        nozzles.save(new FuelNozzle(d1, 1, t1, new BigDecimal("1000")));
        Router.Builder routes = Router.builder();
        new MeterReadingController(new DefaultMeterReadingService(new InMemoryMeterReadingRepository(clock), new InMemoryShiftRepository(),
                nozzles, dispensers, tanks, TransactionOperations.passThrough(), new RecordingAuditLogger(), clock)).registerRoutes(routes);
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1),
                HttpPipeline.builder(routes.build())
                        .globalMiddleware(new RequestContextMiddleware())
                        .routeMiddleware(new AuthenticationMiddleware(jwt))
                        .routeMiddleware(new AuthorizationMiddleware())
                        .build());
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpResponse<String> send(String method, String path, String json, RoleCode role) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + jwt.issue(new AuthenticatedUser(1, "user", Set.of(role))).value())
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> open(String opening) throws Exception {
        return send("POST", "/api/v1/nozzles/1/meter-readings", "{\"shiftId\":1,\"readingDate\":\"" + yesterday
                + "\",\"openingReading\":" + opening + "}", RoleCode.EMPLOYEE);
    }

    @Test
    @DisplayName("an attendant opens and closes a shift's reading; the dispensed quantity is exact")
    void attendantShift() throws Exception {
        HttpResponse<String> opened = open("1000");
        assertEquals(201, opened.statusCode(), opened.body());
        String location = opened.headers().firstValue("Location").orElseThrow();

        HttpResponse<String> closed = send("POST", location + "/close", "{\"closingReading\":1450.125}", RoleCode.EMPLOYEE);

        assertEquals(200, closed.statusCode(), closed.body());
        assertTrue(closed.body().contains("\"dispensedLitres\":450.125"), closed.body());
        assertTrue(closed.body().contains("\"status\":\"CLOSED\""), closed.body());
        assertTrue(closed.body().contains("\"nozzleLabel\":\"D1-N1\""), closed.body());
        assertTrue(send("GET", "/api/v1/shifts", null, RoleCode.EMPLOYEE).body().contains("\"startTime\":\"06:00:00\""));
    }

    @Test
    @DisplayName("attendants can't correct or see the discrepancy report; managers can")
    void review() throws Exception {
        String location = open("1012.5").headers().firstValue("Location").orElseThrow();

        assertEquals(403, send("PATCH", location, "{\"openingReading\":1000,\"reason\":\"Typo\"}", RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("GET", "/api/v1/meter-readings/discrepancies", null, RoleCode.EMPLOYEE).statusCode());
        HttpResponse<String> report = send("GET", "/api/v1/meter-readings/discrepancies", null, RoleCode.MANAGER);
        assertTrue(report.body().contains("\"openingGapLitres\":12.500"), report.body());

        HttpResponse<String> corrected = send("PATCH", location, "{\"openingReading\":1000,\"reason\":\"Misread the dial\"}",
                RoleCode.MANAGER);
        assertEquals(200, corrected.statusCode(), corrected.body());
        assertTrue(corrected.body().contains("\"openingGapLitres\":0.000"), corrected.body());
        assertEquals(403, send("GET", "/api/v1/meter-readings", null, RoleCode.CUSTOMER).statusCode());
    }

    @Test
    @DisplayName("business rules are 409s with codes")
    void conflicts() throws Exception {
        HttpResponse<String> behind = open("999");
        open("1000");
        HttpResponse<String> twice = open("1000");

        assertEquals(409, behind.statusCode());
        assertTrue(behind.body().contains("\"code\":\"METER_BEHIND\""), behind.body());
        assertEquals(409, twice.statusCode());
        assertTrue(twice.body().contains("\"code\":\"READING_ALREADY_OPEN\""), twice.body());
        assertEquals(404, send("POST", "/api/v1/nozzles/9/meter-readings",
                "{\"shiftId\":1,\"readingDate\":\"" + yesterday + "\",\"openingReading\":1}",
                RoleCode.EMPLOYEE).statusCode());
    }
}
