package com.petrolpump.controller.tank;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryTankCalibrationRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.tank.DefaultTankCalibrationService;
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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Calibration over HTTP with authentication and authorization. */
class TankCalibrationHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String CHART = "{\"points\":[{\"dipMm\":2000,\"volumeLitres\":20000},"
            + "{\"dipMm\":0,\"volumeLitres\":0},{\"dipMm\":1000,\"volumeLitres\":9000}]}";

    private HttpServerApplication app;
    private JwtService jwt;
    private String calibration;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        long tankId = tanks.save(new FuelTank("T1", 1, new BigDecimal("20000"), new BigDecimal("2000"))).id();
        calibration = "/api/v1/fuel-tanks/" + tankId + "/calibration";
        Router.Builder routes = Router.builder();
        new TankCalibrationController(new DefaultTankCalibrationService(tanks, new InMemoryTankCalibrationRepository(),
                TransactionOperations.passThrough(), new RecordingAuditLogger())).registerRoutes(routes);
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
    @DisplayName("a manager replaces the chart and converts a dip; the chart comes back sorted")
    void managerFlow() throws Exception {
        HttpResponse<String> replaced = send("PUT", calibration, CHART, RoleCode.MANAGER);
        HttpResponse<String> volume = send("GET", calibration + "/volume?dipMm=1500.5", null, RoleCode.MANAGER);

        assertEquals(200, replaced.statusCode(), replaced.body());
        assertTrue(replaced.body().indexOf("\"dipMm\":0.0") < replaced.body().indexOf("\"dipMm\":2000.0"), replaced.body());
        assertEquals(200, volume.statusCode(), volume.body());
        assertTrue(volume.body().contains("\"volumeLitres\":14505.500"), volume.body());
        assertTrue(volume.body().contains("\"interpolated\":true"), volume.body());
    }

    @Test
    @DisplayName("employees can't read charts; customers can't either; nobody without TANK_CALIBRATE replaces one")
    void permissions() throws Exception {
        assertEquals(403, send("GET", calibration, null, RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("PUT", calibration, CHART, RoleCode.CUSTOMER).statusCode());
        assertEquals(200, send("PUT", calibration, CHART, RoleCode.ADMIN).statusCode());
    }

    @Test
    @DisplayName("a chart beyond the capacity is 422; a dip beyond the chart is 422; no chart yet is 409")
    void errors() throws Exception {
        assertEquals(409, send("GET", calibration + "/volume?dipMm=10", null, RoleCode.MANAGER).statusCode());
        assertEquals(422, send("PUT", calibration, "{\"points\":[{\"dipMm\":0,\"volumeLitres\":0},"
                + "{\"dipMm\":3000,\"volumeLitres\":25000}]}", RoleCode.MANAGER).statusCode());

        send("PUT", calibration, CHART, RoleCode.MANAGER);
        assertEquals(422, send("GET", calibration + "/volume?dipMm=2000.1", null, RoleCode.MANAGER).statusCode());
    }
}
