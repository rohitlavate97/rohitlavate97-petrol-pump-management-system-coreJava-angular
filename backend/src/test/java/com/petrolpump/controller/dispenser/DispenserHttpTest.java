package com.petrolpump.controller.dispenser;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.dispenser.DefaultDispenserService;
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

/** Dispensers over HTTP, with authentication and authorization. */
class DispenserHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String D1 = "{\"code\":\"D1\",\"name\":\"Front island\",\"make\":\"Tokheim\",\"serialNumber\":\"tk-100\","
            + "\"installedOn\":\"2024-05-01\"}";

    private HttpServerApplication app;
    private JwtService jwt;

    @BeforeEach
    void setUp() throws Exception {
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);
        Router.Builder routes = Router.builder();
        new DispenserController(new DefaultDispenserService(new InMemoryDispenserRepository(clock), TransactionOperations.passThrough(),
                new RecordingAuditLogger()), new DispenserValidators(clock)).registerRoutes(routes);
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
    @DisplayName("an admin creates, reads, edits and deletes a dispenser; dates travel as ISO strings")
    void lifecycle() throws Exception {
        HttpResponse<String> created = send("POST", "/api/v1/dispensers", D1, RoleCode.ADMIN);
        assertEquals(201, created.statusCode(), created.body());
        assertTrue(created.body().contains("\"serialNumber\":\"TK-100\""), created.body());
        assertTrue(created.body().contains("\"installedOn\":\"2024-05-01\""), created.body());
        assertTrue(created.body().contains("\"canDispense\":true"), created.body());
        String location = created.headers().firstValue("Location").orElseThrow();

        assertEquals(200, send("GET", location, null, RoleCode.ADMIN).statusCode());
        HttpResponse<String> updated = send("PUT", location, "{\"code\":\"D1\",\"name\":\"Rear island\"}", RoleCode.ADMIN);
        assertTrue(updated.body().contains("\"name\":\"Rear island\""), updated.body());
        assertTrue(updated.body().contains("\"installedOn\":null"), updated.body());
        assertEquals(204, send("DELETE", location, null, RoleCode.ADMIN).statusCode());
        assertEquals(404, send("GET", location, null, RoleCode.ADMIN).statusCode());
    }

    @Test
    @DisplayName("a manager reads and takes a dispenser out of service but can't create, edit or delete")
    void manager() throws Exception {
        String location = send("POST", "/api/v1/dispensers", D1, RoleCode.ADMIN).headers().firstValue("Location").orElseThrow();

        HttpResponse<String> maintenance = send("PATCH", location + "/status", "{\"status\":\"MAINTENANCE\"}", RoleCode.MANAGER);
        HttpResponse<String> listed = send("GET", "/api/v1/dispensers?status=MAINTENANCE", null, RoleCode.MANAGER);

        assertEquals(200, maintenance.statusCode(), maintenance.body());
        assertTrue(maintenance.body().contains("\"canDispense\":false"), maintenance.body());
        assertTrue(listed.body().contains("\"totalItems\":1"), listed.body());
        assertEquals(403, send("POST", "/api/v1/dispensers", D1.replace("D1", "D2"), RoleCode.MANAGER).statusCode());
        assertEquals(403, send("PUT", location, "{\"code\":\"D1\",\"name\":\"X\"}", RoleCode.MANAGER).statusCode());
        assertEquals(403, send("DELETE", location, null, RoleCode.MANAGER).statusCode());
    }

    @Test
    @DisplayName("employees (attendants) may look at dispensers but change nothing; customers have no access")
    void others() throws Exception {
        String location = send("POST", "/api/v1/dispensers", D1, RoleCode.ADMIN).headers().firstValue("Location").orElseThrow();

        assertEquals(200, send("GET", "/api/v1/dispensers", null, RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("PATCH", location + "/status", "{\"status\":\"MAINTENANCE\"}", RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("GET", "/api/v1/dispensers", null, RoleCode.CUSTOMER).statusCode());
    }

    @Test
    @DisplayName("duplicates are 409, invalid input 422 with the field, unknown ids 404")
    void errors() throws Exception {
        send("POST", "/api/v1/dispensers", D1, RoleCode.ADMIN);

        HttpResponse<String> sameCode = send("POST", "/api/v1/dispensers", "{\"code\":\"D1\",\"name\":\"Other\"}", RoleCode.ADMIN);
        HttpResponse<String> sameSerial = send("POST", "/api/v1/dispensers",
                "{\"code\":\"D2\",\"name\":\"Other\",\"serialNumber\":\"TK-100\"}", RoleCode.ADMIN);
        HttpResponse<String> future = send("POST", "/api/v1/dispensers",
                "{\"code\":\"D3\",\"name\":\"Other\",\"installedOn\":\"2999-01-01\"}", RoleCode.ADMIN);

        assertEquals(409, sameCode.statusCode());
        assertTrue(sameCode.body().contains("\"code\":\"DUPLICATE_RESOURCE\""), sameCode.body());
        assertEquals(409, sameSerial.statusCode());
        assertEquals(422, future.statusCode());
        assertTrue(future.body().contains("\"field\":\"installedOn\""), future.body());
        assertEquals(404, send("PATCH", "/api/v1/dispensers/99/status", "{\"status\":\"ACTIVE\"}", RoleCode.ADMIN).statusCode());
    }
}
