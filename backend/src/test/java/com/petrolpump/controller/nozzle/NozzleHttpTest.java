package com.petrolpump.controller.nozzle;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.dispenser.DispenserController;
import com.petrolpump.controller.fuel.FuelCategoryController;
import com.petrolpump.controller.tank.FuelTankController;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.fuel.InMemoryFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.fuel.DefaultFuelCategoryService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.tank.DefaultFuelTankService;
import com.petrolpump.validation.dispenser.DispenserValidators;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Nozzles over HTTP with tanks and dispensers, authentication and authorization. */
class NozzleHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private HttpServerApplication app;
    private JwtService jwt;

    @BeforeEach
    void setUp() throws Exception {
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);
        InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(clock);
        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock)
                .inUseWhen(id -> !nozzles.findByDispenser(id).isEmpty());
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock)
                .inUseWhen(id -> nozzles.findAll().stream().anyMatch(n -> n.tankId() == id));
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        RecordingAuditLogger audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();
        Router.Builder routes = Router.builder();
        new FuelCategoryController(new DefaultFuelCategoryService(categories, new InMemoryFuelPriceHistoryRepository(), tx, audit, clock))
                .registerRoutes(routes);
        new FuelTankController(new DefaultFuelTankService(tanks, new InMemoryStockLedgerRepository(), categories, tx, audit, clock))
                .registerRoutes(routes);
        new DispenserController(new DefaultDispenserService(dispensers, tx, audit), new DispenserValidators(clock)).registerRoutes(routes);
        new NozzleController(new DefaultNozzleService(nozzles, dispensers, tanks, categories, tx, audit)).registerRoutes(routes);
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1),
                HttpPipeline.builder(routes.build())
                        .globalMiddleware(new RequestContextMiddleware())
                        .routeMiddleware(new AuthenticationMiddleware(jwt))
                        .routeMiddleware(new AuthorizationMiddleware())
                        .build());
        app.start();
        assertEquals(201, send("POST", "/api/v1/fuel-categories",
                "{\"code\":\"PETROL\",\"name\":\"Petrol\",\"description\":null,\"pricePerLitre\":105.5}", RoleCode.ADMIN).statusCode());
        assertEquals(201, send("POST", "/api/v1/fuel-tanks", "{\"tankNumber\":\"T1\",\"fuelCategoryId\":1,"
                + "\"capacityLitres\":20000,\"minThresholdLitres\":2000,\"openingStockLitres\":0}", RoleCode.ADMIN).statusCode());
        assertEquals(201, send("POST", "/api/v1/dispensers", "{\"code\":\"D1\",\"name\":\"Front\"}", RoleCode.ADMIN).statusCode());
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

    private HttpResponse<String> fit(int number) throws Exception {
        return send("POST", "/api/v1/dispensers/1/nozzles", "{\"nozzleNumber\":" + number + ",\"tankId\":1,"
                + "\"openingMeterReading\":125430.5}", RoleCode.ADMIN);
    }

    @Test
    @DisplayName("an admin fits a nozzle: label, fuel, exact reading, canDispense; it is listed under its dispenser")
    void fit() throws Exception {
        HttpResponse<String> fitted = fit(1);

        assertEquals(201, fitted.statusCode(), fitted.body());
        assertTrue(fitted.body().contains("\"label\":\"D1-N1\""), fitted.body());
        assertTrue(fitted.body().contains("\"fuelCategoryCode\":\"PETROL\""), fitted.body());
        assertTrue(fitted.body().contains("\"openingMeterReading\":125430.500"), fitted.body());
        assertTrue(fitted.body().contains("\"canDispense\":true"), fitted.body());
        assertEquals("/api/v1/nozzles/1", fitted.headers().firstValue("Location").orElseThrow());
        assertTrue(send("GET", "/api/v1/dispensers/1/nozzles", null, RoleCode.MANAGER).body().contains("\"D1-N1\""));
        assertTrue(send("GET", "/api/v1/nozzles?tankId=1", null, RoleCode.MANAGER).body().contains("\"totalItems\":1"));
    }

    @Test
    @DisplayName("a manager takes a nozzle out of service but can't fit, edit or remove one")
    void manager() throws Exception {
        fit(1);

        HttpResponse<String> maintenance = send("PATCH", "/api/v1/nozzles/1/status", "{\"status\":\"MAINTENANCE\"}", RoleCode.MANAGER);

        assertEquals(200, maintenance.statusCode(), maintenance.body());
        assertTrue(maintenance.body().contains("\"canDispense\":false"), maintenance.body());
        assertEquals(403, send("POST", "/api/v1/dispensers/1/nozzles", "{\"nozzleNumber\":2,\"tankId\":1}", RoleCode.MANAGER).statusCode());
        assertEquals(403, send("PUT", "/api/v1/nozzles/1", "{\"nozzleNumber\":2,\"tankId\":1}", RoleCode.MANAGER).statusCode());
        assertEquals(403, send("DELETE", "/api/v1/nozzles/1", null, RoleCode.MANAGER).statusCode());
        assertEquals(200, send("GET", "/api/v1/nozzles", null, RoleCode.EMPLOYEE).statusCode(), "attendants see the nozzles");
        assertEquals(403, send("PATCH", "/api/v1/nozzles/1/status", "{\"status\":\"ACTIVE\"}", RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("GET", "/api/v1/nozzles", null, RoleCode.CUSTOMER).statusCode());
    }

    @Test
    @DisplayName("conflicts: duplicate number, unknown tank, deleting a tank or dispenser that still has nozzles")
    void conflicts() throws Exception {
        fit(1);

        HttpResponse<String> duplicate = fit(1);
        HttpResponse<String> unknownTank = send("POST", "/api/v1/dispensers/1/nozzles", "{\"nozzleNumber\":2,\"tankId\":99}", RoleCode.ADMIN);
        HttpResponse<String> deleteTank = send("DELETE", "/api/v1/fuel-tanks/1", null, RoleCode.ADMIN);
        HttpResponse<String> deleteDispenser = send("DELETE", "/api/v1/dispensers/1", null, RoleCode.ADMIN);

        assertEquals(409, duplicate.statusCode());
        assertEquals(422, unknownTank.statusCode());
        assertTrue(unknownTank.body().contains("\"field\":\"tankId\""), unknownTank.body());
        assertEquals(409, deleteTank.statusCode());
        assertTrue(deleteTank.body().contains("\"code\":\"RESOURCE_IN_USE\""), deleteTank.body());
        assertEquals(409, deleteDispenser.statusCode());

        assertEquals(204, send("DELETE", "/api/v1/nozzles/1", null, RoleCode.ADMIN).statusCode());
        assertEquals(204, send("DELETE", "/api/v1/dispensers/1", null, RoleCode.ADMIN).statusCode());
        assertEquals(204, send("DELETE", "/api/v1/fuel-tanks/1", null, RoleCode.ADMIN).statusCode());
    }

    @Test
    @DisplayName("an active nozzle can't be moved to another tank (409 NOZZLE_ACTIVE)")
    void moveActive() throws Exception {
        fit(1);
        send("POST", "/api/v1/fuel-tanks", "{\"tankNumber\":\"T2\",\"fuelCategoryId\":1,\"capacityLitres\":10000,"
                + "\"minThresholdLitres\":1000}", RoleCode.ADMIN);

        HttpResponse<String> moved = send("PUT", "/api/v1/nozzles/1", "{\"nozzleNumber\":1,\"tankId\":2}", RoleCode.ADMIN);

        assertEquals(409, moved.statusCode());
        assertTrue(moved.body().contains("\"code\":\"NOZZLE_ACTIVE\""), moved.body());
    }
}
