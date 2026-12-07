package com.petrolpump.controller.fuel;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.fuel.InMemoryFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.fuel.DefaultFuelCategoryService;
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

/** Fuel categories over HTTP with authentication and authorization, seen by each role. */
class FuelCategoryHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private HttpServerApplication app;
    private JwtService jwt;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);
        Router.Builder routes = Router.builder();
        new FuelCategoryController(new DefaultFuelCategoryService(new InMemoryFuelCategoryRepository(clock),
                new InMemoryFuelPriceHistoryRepository(), TransactionOperations.passThrough(), new RecordingAuditLogger(), clock))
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

    private String token(RoleCode role) {
        return jwt.issue(new AuthenticatedUser(role.ordinal() + 1, role.name().toLowerCase(), Set.of(role))).value();
    }

    private HttpResponse<String> send(String method, String path, String json, RoleCode role) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + token(role))
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String createPetrol() throws Exception {
        HttpResponse<String> created = send("POST", "/api/v1/fuel-categories",
                "{\"code\":\"PETROL\",\"name\":\"Petrol\",\"description\":\"Regular\",\"pricePerLitre\":105.5}", RoleCode.ADMIN);
        assertEquals(201, created.statusCode(), created.body());
        return created.headers().firstValue("Location").orElseThrow();
    }

    @Test
    @DisplayName("admin creates and re-prices; prices are exact decimals in JSON; history newest first")
    void adminFlow() throws Exception {
        String petrol = createPetrol();

        HttpResponse<String> repriced = send("PATCH", petrol + "/price", "{\"pricePerLitre\":106.2,\"reason\":\"OMC revision\"}", RoleCode.ADMIN);
        HttpResponse<String> history = send("GET", petrol + "/price-history", null, RoleCode.ADMIN);

        assertEquals(200, repriced.statusCode(), repriced.body());
        assertTrue(repriced.body().contains("\"pricePerLitre\":106.20"), repriced.body());
        assertTrue(history.body().contains("\"totalItems\":2"), history.body());
        assertTrue(history.body().indexOf("\"newPrice\":106.20") < history.body().indexOf("\"newPrice\":105.50"),
                "newest first: " + history.body());
    }

    @Test
    @DisplayName("each role sees exactly what the permission matrix allows")
    void permissionMatrix() throws Exception {
        String petrol = createPetrol();
        String reprice = "{\"pricePerLitre\":107,\"reason\":\"test change\"}";

        assertEquals(200, send("GET", petrol + "/price-history", null, RoleCode.MANAGER).statusCode());
        assertEquals(403, send("PATCH", petrol + "/price", reprice, RoleCode.MANAGER).statusCode(), "managers don't re-price");
        assertEquals(200, send("GET", "/api/v1/fuel-categories", null, RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("GET", petrol + "/price-history", null, RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("GET", "/api/v1/fuel-categories", null, RoleCode.CUSTOMER).statusCode());
        assertEquals(200, send("PATCH", petrol + "/price", reprice, RoleCode.SUPER_ADMIN).statusCode());
    }

    @Test
    @DisplayName("duplicates 409, unchanged price 422, delete 204 then 404")
    void errors() throws Exception {
        String petrol = createPetrol();

        assertEquals(409, send("POST", "/api/v1/fuel-categories",
                "{\"code\":\"XP\",\"name\":\"petrol\",\"description\":null,\"pricePerLitre\":1}", RoleCode.ADMIN).statusCode());
        assertEquals(422, send("PATCH", petrol + "/price", "{\"pricePerLitre\":105.50,\"reason\":\"no change\"}", RoleCode.ADMIN).statusCode());
        assertEquals(204, send("DELETE", petrol, null, RoleCode.ADMIN).statusCode());
        assertEquals(404, send("GET", petrol, null, RoleCode.ADMIN).statusCode());
    }
}
