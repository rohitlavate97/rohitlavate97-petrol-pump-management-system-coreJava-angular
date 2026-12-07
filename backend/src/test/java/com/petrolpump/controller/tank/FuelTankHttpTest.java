package com.petrolpump.controller.tank;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.fuel.FuelCategoryController;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.fuel.InMemoryFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.fuel.DefaultFuelCategoryService;
import com.petrolpump.service.tank.DefaultFuelTankService;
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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Fuel categories and tanks together over HTTP, with authentication and authorization. */
class FuelTankHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private HttpServerApplication app;
    private JwtService jwt;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        // The fake category repository learns "in use" from the tank fake, as the SQL version does from fuel_tanks.
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock) {
            @Override
            public boolean isInUse(long id) {
                return tanks.findAll().stream().anyMatch(tank -> tank.fuelCategoryId() == id);
            }
        };
        RecordingAuditLogger audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();
        Router.Builder routes = Router.builder();
        new FuelCategoryController(new DefaultFuelCategoryService(categories, new InMemoryFuelPriceHistoryRepository(), tx, audit, clock))
                .registerRoutes(routes);
        new FuelTankController(new DefaultFuelTankService(tanks, new InMemoryStockLedgerRepository(), categories, tx, audit, clock))
                .registerRoutes(routes);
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

    private String setUpTank() throws Exception {
        HttpResponse<String> fuel = send("POST", "/api/v1/fuel-categories",
                "{\"code\":\"PETROL\",\"name\":\"Petrol\",\"description\":null,\"pricePerLitre\":105.5}", RoleCode.ADMIN);
        String fuelId = fuel.headers().firstValue("Location").orElseThrow().replaceAll(".*/", "");
        HttpResponse<String> tank = send("POST", "/api/v1/fuel-tanks", "{\"tankNumber\":\"T1\",\"fuelCategoryId\":" + fuelId
                + ",\"capacityLitres\":20000,\"minThresholdLitres\":6000,\"openingStockLitres\":5000.5}", RoleCode.ADMIN);
        assertEquals(201, tank.statusCode(), tank.body());
        return fuelId;
    }

    @Test
    @DisplayName("a manager sees stock, fill percentage, low-stock flag and the fuel's name")
    void managerReads() throws Exception {
        setUpTank();

        HttpResponse<String> list = send("GET", "/api/v1/fuel-tanks", null, RoleCode.MANAGER);

        assertEquals(200, list.statusCode(), list.body());
        assertTrue(list.body().contains("\"currentStockLitres\":5000.500"), list.body());
        assertTrue(list.body().contains("\"fillPercent\":25.0"), list.body());
        assertTrue(list.body().contains("\"lowStock\":true"), "5000.5 L is below the 6000 L threshold: " + list.body());
        assertTrue(list.body().contains("\"fuelCategoryName\":\"Petrol\""), list.body());
    }

    @Test
    @DisplayName("managers can't change tanks; employees can't even see them")
    void permissions() throws Exception {
        setUpTank();

        assertEquals(403, send("POST", "/api/v1/fuel-tanks", "{\"tankNumber\":\"T2\",\"fuelCategoryId\":1,"
                + "\"capacityLitres\":1000,\"minThresholdLitres\":0,\"openingStockLitres\":null}", RoleCode.MANAGER).statusCode());
        assertEquals(403, send("GET", "/api/v1/fuel-tanks", null, RoleCode.EMPLOYEE).statusCode());
    }

    @Test
    @DisplayName("a fuel category can't be deleted while a tank holds it; a non-empty tank can't be deleted either")
    void inUse() throws Exception {
        String fuelId = setUpTank();

        HttpResponse<String> deleteFuel = send("DELETE", "/api/v1/fuel-categories/" + fuelId, null, RoleCode.ADMIN);
        HttpResponse<String> deleteTank = send("DELETE", "/api/v1/fuel-tanks/1", null, RoleCode.ADMIN);

        assertEquals(409, deleteFuel.statusCode());
        assertTrue(deleteFuel.body().contains("\"code\":\"RESOURCE_IN_USE\""), deleteFuel.body());
        assertEquals(409, deleteTank.statusCode());
        assertTrue(deleteTank.body().contains("\"code\":\"TANK_NOT_EMPTY\""), deleteTank.body());
    }
}
