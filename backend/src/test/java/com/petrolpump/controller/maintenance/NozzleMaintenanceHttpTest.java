package com.petrolpump.controller.maintenance;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.nozzle.NozzleController;
import com.petrolpump.controller.reading.MeterReadingController;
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
import com.petrolpump.repository.maintenance.InMemoryNozzleMaintenanceRepository;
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
import com.petrolpump.service.maintenance.DefaultNozzleMaintenanceService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.reading.DefaultMeterReadingService;
import com.petrolpump.validation.maintenance.NozzleMaintenanceValidators;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** End-to-end nozzle maintenance HTTP flow with nozzles, meter readings, auth and authorization. */
class NozzleMaintenanceHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private HttpServerApplication app;
    private JwtService jwt;
    private Instant startedAt;
    private Instant completedAt;
    private String yesterday;

    @BeforeEach
    void setUp() throws Exception {
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        Instant now = clock.instant();
        startedAt = now.minus(Duration.ofMinutes(90));
        completedAt = now.minus(Duration.ofMinutes(15));
        yesterday = LocalDate.now(clock).minusDays(1).toString();
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);

        InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(clock);
        InMemoryMeterReadingRepository readings = new InMemoryMeterReadingRepository(clock);
        InMemoryNozzleMaintenanceRepository maintenanceLogs = InMemoryNozzleMaintenanceRepository.withNozzles(clock, nozzles);
        nozzles.openReadingWhen(id -> readings.findOpenByNozzle(id).isPresent());
        nozzles.openMaintenanceWhen(id -> maintenanceLogs.findOpenByNozzle(id).isPresent());

        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock);
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        long petrol = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();
        long d1 = dispensers.save(new Dispenser("D1", "Front", null, null, null)).id();
        long t1 = tanks.save(new FuelTank("T1", petrol, new BigDecimal("20000"), new BigDecimal("2000"))).id();
        nozzles.save(new FuelNozzle(d1, 1, t1, new BigDecimal("1000")));

        RecordingAuditLogger audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();
        Router.Builder routes = Router.builder();
        new NozzleController(new DefaultNozzleService(nozzles, dispensers, tanks, categories, tx, audit)).registerRoutes(routes);
        new MeterReadingController(new DefaultMeterReadingService(readings, new InMemoryShiftRepository(), nozzles, dispensers,
                tanks, tx, audit, clock)).registerRoutes(routes);
        new NozzleMaintenanceController(new DefaultNozzleMaintenanceService(maintenanceLogs, nozzles, dispensers, tx, audit, clock),
                new NozzleMaintenanceValidators(clock)).registerRoutes(routes);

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

    @Test
    @DisplayName("starting maintenance takes nozzle out of service, blocks status changes, and completing computes duration/cost")
    void maintenanceLifecycleOverHttp() throws Exception {
        HttpResponse<String> forbidden = send("POST", "/api/v1/nozzles/1/maintenance",
                "{\"maintenanceType\":\"REPAIR\",\"description\":\"Seal leak\"}", RoleCode.EMPLOYEE);
        assertEquals(403, forbidden.statusCode());

        HttpResponse<String> started = send("POST", "/api/v1/nozzles/1/maintenance",
                "{\"maintenanceType\":\"CALIBRATION\",\"description\":\"W&M calibration\",\"startedAt\":\"" + startedAt
                        + "\",\"performedBy\":\"Weights & Measures\"}", RoleCode.MANAGER);
        assertEquals(201, started.statusCode(), started.body());
        String location = started.headers().firstValue("Location").orElseThrow();
        assertTrue(started.body().contains("\"status\":\"IN_PROGRESS\""), started.body());

        // Nozzle is now in MAINTENANCE and pinned by the open log
        assertTrue(send("GET", "/api/v1/nozzles/1", null, RoleCode.EMPLOYEE).body().contains("\"status\":\"MAINTENANCE\""));
        HttpResponse<String> blockedReading = send("POST", "/api/v1/nozzles/1/meter-readings",
                "{\"shiftId\":1,\"readingDate\":\"" + yesterday + "\",\"openingReading\":1000}", RoleCode.EMPLOYEE);
        assertEquals(409, blockedReading.statusCode());
        assertTrue(blockedReading.body().contains("\"code\":\"NOZZLE_NOT_IN_SERVICE\""), blockedReading.body());

        HttpResponse<String> blockedStatus = send("PATCH", "/api/v1/nozzles/1/status",
                "{\"status\":\"ACTIVE\"}", RoleCode.MANAGER);
        assertEquals(409, blockedStatus.statusCode());
        assertTrue(blockedStatus.body().contains("\"code\":\"MAINTENANCE_OPEN\""), blockedStatus.body());

        HttpResponse<String> completed = send("POST", location + "/complete",
                "{\"cost\":1250.50,\"completedAt\":\"" + completedAt + "\",\"returnToService\":true}", RoleCode.MANAGER);
        assertEquals(200, completed.statusCode(), completed.body());
        assertTrue(completed.body().contains("\"durationMinutes\":75"), completed.body());
        assertTrue(completed.body().contains("\"cost\":1250.50"), completed.body());
        assertTrue(send("GET", "/api/v1/nozzles/1", null, RoleCode.EMPLOYEE).body().contains("\"status\":\"ACTIVE\""));

        HttpResponse<String> summary = send("GET", "/api/v1/nozzles/1/maintenance/summary", null, RoleCode.EMPLOYEE);
        assertEquals(200, summary.statusCode());
        assertTrue(summary.body().contains("\"totalDurationMinutes\":75"), summary.body());
        assertTrue(summary.body().contains("\"totalCost\":1250.50"), summary.body());

        HttpResponse<String> across = send("GET", "/api/v1/nozzle-maintenance/summary", null, RoleCode.MANAGER);
        assertEquals(200, across.statusCode());
        assertTrue(across.body().contains("\"nozzleLabel\":\"D1-N1\""), across.body());
    }

    @Test
    @DisplayName("open meter reading refuses starting maintenance with 409 READING_OPEN")
    void openReadingBlocksMaintenance() throws Exception {
        assertEquals(201, send("POST", "/api/v1/nozzles/1/meter-readings",
                "{\"shiftId\":1,\"readingDate\":\"" + yesterday + "\",\"openingReading\":1000}", RoleCode.EMPLOYEE).statusCode());

        HttpResponse<String> refused = send("POST", "/api/v1/nozzles/1/maintenance",
                "{\"maintenanceType\":\"REPAIR\",\"description\":\"Fix hose\"}", RoleCode.MANAGER);

        assertEquals(409, refused.statusCode());
        assertTrue(refused.body().contains("\"code\":\"READING_OPEN\""), refused.body());
    }
}
