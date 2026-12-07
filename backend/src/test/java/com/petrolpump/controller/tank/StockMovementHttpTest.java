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
import com.petrolpump.service.tank.DefaultStockMovementService;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stock adjustments and the ledger over HTTP, with authentication and authorization. */
class StockMovementHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String ADJUST = "/api/v1/fuel-tanks/1/stock-adjustments";
    private static final String MOVEMENTS = "/api/v1/fuel-tanks/1/stock-movements";

    private HttpServerApplication app;
    private JwtService jwt;
    private Clock clock;

    @BeforeEach
    void setUp() throws Exception {
        clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        InMemoryStockLedgerRepository ledger = new InMemoryStockLedgerRepository();
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        RecordingAuditLogger audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();
        Router.Builder routes = Router.builder();
        new FuelCategoryController(new DefaultFuelCategoryService(categories, new InMemoryFuelPriceHistoryRepository(), tx, audit, clock))
                .registerRoutes(routes);
        new FuelTankController(new DefaultFuelTankService(tanks, ledger, categories, tx, audit, clock)).registerRoutes(routes);
        new StockMovementController(new DefaultStockMovementService(tanks, ledger, categories, tx, audit, clock)).registerRoutes(routes);
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1),
                HttpPipeline.builder(routes.build())
                        .globalMiddleware(new RequestContextMiddleware())
                        .routeMiddleware(new AuthenticationMiddleware(jwt))
                        .routeMiddleware(new AuthorizationMiddleware())
                        .build());
        app.start();
        HttpResponse<String> fuel = send("POST", "/api/v1/fuel-categories",
                "{\"code\":\"PETROL\",\"name\":\"Petrol\",\"description\":null,\"pricePerLitre\":105.5}", RoleCode.ADMIN);
        String fuelId = fuel.headers().firstValue("Location").orElseThrow().replaceAll(".*/", "");
        HttpResponse<String> tank = send("POST", "/api/v1/fuel-tanks", "{\"tankNumber\":\"T1\",\"fuelCategoryId\":" + fuelId
                + ",\"capacityLitres\":20000,\"minThresholdLitres\":2000,\"openingStockLitres\":5000}", RoleCode.ADMIN);
        assertEquals(201, tank.statusCode(), tank.body());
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

    private static String adjustment(String direction, String litres, String reason) {
        return "{\"direction\":\"" + direction + "\",\"quantityLitres\":" + litres + ",\"reason\":\"" + reason + "\"}";
    }

    @Test
    @DisplayName("a manager books a loss: 201, the signed ledger row, the new stock, and the row is then readable")
    void managerAdjusts() throws Exception {
        HttpResponse<String> adjusted = send("POST", ADJUST, adjustment("LOSS", "12.5", "Evaporation loss at morning dip"),
                RoleCode.MANAGER);

        assertEquals(201, adjusted.statusCode(), adjusted.body());
        assertTrue(adjusted.body().contains("\"type\":\"ADJUSTMENT_LOSS\""), adjusted.body());
        assertTrue(adjusted.body().contains("\"quantityLitres\":-12.500"), adjusted.body());
        assertTrue(adjusted.body().contains("\"balanceAfterLitres\":4987.500"), adjusted.body());
        assertTrue(adjusted.body().contains("\"currentStockLitres\":4987.500"), adjusted.body());
        String location = adjusted.headers().firstValue("Location").orElseThrow();
        assertEquals(MOVEMENTS + "/2", location);

        HttpResponse<String> row = send("GET", location, null, RoleCode.MANAGER);
        assertEquals(200, row.statusCode(), row.body());
        assertTrue(row.body().contains("\"reason\":\"Evaporation loss at morning dip\""), row.body());
    }

    @Test
    @DisplayName("the ledger lists today's movements newest first, filtered by type")
    void ledger() throws Exception {
        send("POST", ADJUST, adjustment("GAIN", "40", "Temperature expansion"), RoleCode.ADMIN);
        send("POST", ADJUST, adjustment("LOSS", "3.25", "Evaporation"), RoleCode.MANAGER);
        String today = LocalDate.now(clock).toString();

        HttpResponse<String> all = send("GET", MOVEMENTS + "?from=" + today + "&to=" + today, null, RoleCode.MANAGER);
        HttpResponse<String> losses = send("GET", MOVEMENTS + "?type=ADJUSTMENT_LOSS", null, RoleCode.MANAGER);
        HttpResponse<String> yesterday = send("GET", MOVEMENTS + "?to=" + LocalDate.now(clock).minusDays(1), null, RoleCode.MANAGER);

        assertEquals(200, all.statusCode(), all.body());
        assertTrue(all.body().contains("\"totalItems\":3"), all.body());
        assertTrue(all.body().indexOf("ADJUSTMENT_LOSS") < all.body().indexOf("ADJUSTMENT_GAIN"), "newest first: " + all.body());
        assertTrue(all.body().indexOf("ADJUSTMENT_GAIN") < all.body().indexOf("OPENING"), all.body());
        assertTrue(losses.body().contains("\"totalItems\":1"), losses.body());
        assertTrue(yesterday.body().contains("\"totalItems\":0"), yesterday.body());
        assertEquals(400, send("GET", MOVEMENTS + "?from=" + today + "&to=2000-01-01", null, RoleCode.MANAGER).statusCode());
    }

    @Test
    @DisplayName("employees and customers can neither adjust nor read the ledger")
    void permissions() throws Exception {
        for (RoleCode role : new RoleCode[] {RoleCode.EMPLOYEE, RoleCode.CUSTOMER}) {
            assertEquals(403, send("POST", ADJUST, adjustment("GAIN", "1", "Meter drift"), role).statusCode(), role.name());
            assertEquals(403, send("GET", MOVEMENTS, null, role).statusCode(), role.name());
        }
    }

    @Test
    @DisplayName("business rules are 409s with codes; invalid bodies 422 naming the field; unknown tanks 404")
    void errors() throws Exception {
        HttpResponse<String> tooMuch = send("POST", ADJUST, adjustment("LOSS", "5000.001", "Leak found"), RoleCode.MANAGER);
        HttpResponse<String> overflow = send("POST", ADJUST, adjustment("GAIN", "15000.001", "Meter drift"), RoleCode.MANAGER);
        HttpResponse<String> noReason = send("POST", ADJUST, adjustment("LOSS", "1", " "), RoleCode.MANAGER);

        assertEquals(409, tooMuch.statusCode());
        assertTrue(tooMuch.body().contains("\"code\":\"INSUFFICIENT_STOCK\""), tooMuch.body());
        assertEquals(409, overflow.statusCode());
        assertTrue(overflow.body().contains("\"code\":\"CAPACITY_EXCEEDED\""), overflow.body());
        assertEquals(422, noReason.statusCode());
        assertTrue(noReason.body().contains("\"field\":\"reason\""), noReason.body());
        assertEquals(404, send("POST", "/api/v1/fuel-tanks/99/stock-adjustments", adjustment("GAIN", "1", "Meter drift"),
                RoleCode.MANAGER).statusCode());
        assertEquals(404, send("GET", "/api/v1/fuel-tanks/99/stock-movements", null, RoleCode.MANAGER).statusCode());
    }

    @Test
    @DisplayName("after a big loss the tank shows up in the low-stock list for managers")
    void lowStock() throws Exception {
        HttpResponse<String> before = send("GET", "/api/v1/fuel-tanks/low-stock", null, RoleCode.MANAGER);
        send("POST", ADJUST, adjustment("LOSS", "4000", "Leak found at the fill pipe"), RoleCode.MANAGER);
        HttpResponse<String> after = send("GET", "/api/v1/fuel-tanks/low-stock?limit=5", null, RoleCode.MANAGER);

        assertEquals(200, before.statusCode(), before.body());
        assertTrue(before.body().contains("\"data\":[]"), before.body());
        assertTrue(after.body().contains("\"tankNumber\":\"T1\""), after.body());
        assertTrue(after.body().contains("\"shortfallLitres\":1000.000"), after.body());
        assertTrue(after.body().contains("\"percentOfThreshold\":50.0"), after.body());
        assertEquals(403, send("GET", "/api/v1/fuel-tanks/low-stock", null, RoleCode.EMPLOYEE).statusCode());
    }
}
