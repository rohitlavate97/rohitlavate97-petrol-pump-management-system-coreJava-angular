package com.petrolpump.controller.auth;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.CorsConfig;
import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.health.HealthController;
import com.petrolpump.entity.User;
import com.petrolpump.enums.Environment;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.UserStatus;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.CorsMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.middleware.SecurityHeadersMiddleware;
import com.petrolpump.repository.auth.InMemoryRefreshTokenRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.JwtService;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.auth.DefaultLoginService;
import com.petrolpump.service.auth.DefaultRegistrationService;
import com.petrolpump.service.auth.RefreshTokenService;
import com.petrolpump.service.auth.SessionService;
import com.petrolpump.service.health.DefaultHealthService;
import com.petrolpump.service.user.DefaultUserProfileService;
import com.petrolpump.validation.auth.RegisterRequestValidator;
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
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole middleware stack over HTTP: public routes, bearer authentication, CORS preflights. */
class AuthenticationHttpTest {

    private static final RefreshTokenConfig REFRESH = new RefreshTokenConfig(Duration.ofDays(7), false);
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String PASSWORD = "tanker arrives every tuesday";
    private static final String ORIGIN = "http://localhost:4200";

    private HttpServerApplication app;
    private InMemoryUserRepository users;
    private long ashaId;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        SecurityConfig security = new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5, Duration.ofMinutes(15));
        users = new InMemoryUserRepository(clock);
        PasswordHasher hasher = new PasswordHasher(4);
        RecordingAuditLogger audit = new RecordingAuditLogger();
        JwtService jwt = new JwtService(security, clock);
        User asha = new User("asha.k", "asha@example.in", hasher.hash(PASSWORD), "Asha Kulkarni");
        asha.grant(RoleCode.EMPLOYEE);
        ashaId = users.save(asha).id();

        Router.Builder routes = Router.builder();
        new HealthController(new DefaultHealthService(new ApplicationInfo("PPMS", "test", Environment.TEST), clock, List.of()))
                .registerRoutes(routes);
        new AuthController(
                new DefaultRegistrationService(users, hasher, TransactionOperations.passThrough(), audit),
                RegisterRequestValidator.create(new PasswordPolicy()),
                new DefaultLoginService(users, hasher, new SessionService(new RefreshTokenService(
                        new InMemoryRefreshTokenRepository(), users, TransactionOperations.passThrough(), audit,
                        REFRESH, clock), jwt, security), TransactionOperations.passThrough(), audit, security, clock),
                new DefaultUserProfileService(users), new RefreshCookies(REFRESH)).registerRoutes(routes);
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1),
                HttpPipeline.builder(routes.build())
                        .globalMiddleware(new RequestContextMiddleware())
                        .globalMiddleware(new SecurityHeadersMiddleware())
                        .globalMiddleware(new CorsMiddleware(new CorsConfig(Set.of(ORIGIN), CorsConfig.DEFAULT_METHODS,
                                CorsConfig.DEFAULT_ALLOWED_HEADERS, CorsConfig.DEFAULT_EXPOSED_HEADERS, true, 600)))
                        .routeMiddleware(new AuthenticationMiddleware(jwt))
                        .routeMiddleware(new AuthorizationMiddleware())
                        .build());
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path)).timeout(Duration.ofSeconds(5));
    }

    private static HttpResponse<String> send(HttpRequest request) throws Exception {
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String loginToken() throws Exception {
        HttpResponse<String> login = send(request("/api/v1/auth/login")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"identifier\":\"asha.k\",\"password\":\"" + PASSWORD + "\"}"))
                .build());
        Matcher token = Pattern.compile("\"accessToken\":\"([^\"]+)\"").matcher(login.body());
        assertTrue(token.find(), login.body());
        return token.group(1);
    }

    private HttpResponse<String> me(String authorization) throws Exception {
        HttpRequest.Builder builder = request("/api/v1/auth/me").GET();
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return send(builder.build());
    }

    @Test
    @DisplayName("log in, then call a protected endpoint with the bearer token")
    void loginThenMe() throws Exception {
        HttpResponse<String> response = me("Bearer " + loginToken());

        assertEquals(200, response.statusCode(), response.body());
        assertTrue(response.body().contains("\"username\":\"asha.k\""), response.body());
        assertTrue(response.body().contains("\"roles\":[\"EMPLOYEE\"]"), response.body());
        assertTrue(response.body().contains("\"permissions\":[\"FUEL_READ\",\"DISPENSER_READ\",\"METER_READING_RECORD\","
                + "\"METER_READING_READ\",\"SALE_RECORD\",\"SALE_READ\"]"), response.body());
    }

    @Test
    @DisplayName("no or bad token: 401 with WWW-Authenticate and a request id to quote")
    void rejectedWithoutToken() throws Exception {
        for (String header : new String[] {null, "Bearer nonsense", "Basic YXNoYTp4"}) {
            HttpResponse<String> response = me(header);

            assertEquals(401, response.statusCode());
            assertTrue(response.body().contains("\"code\":\"UNAUTHENTICATED\""), response.body());
            assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElse(""));
            assertTrue(response.headers().firstValue("X-Request-Id").isPresent());
        }
    }

    @Test
    @DisplayName("a still-valid token stops working on /auth/me once the account is disabled")
    void disabledAccount() throws Exception {
        String token = loginToken();
        User asha = users.findById(ashaId).orElseThrow();
        asha.changeStatus(UserStatus.DISABLED);
        users.save(asha);

        assertEquals(401, me("Bearer " + token).statusCode());
    }

    @Test
    @DisplayName("public routes and CORS preflights work without a token")
    void publicAndPreflight() throws Exception {
        HttpResponse<String> health = send(request("/api/v1/health").GET().build());
        HttpResponse<String> preflight = send(request("/api/v1/auth/me")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", ORIGIN)
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization")
                .build());

        assertEquals(200, health.statusCode());
        assertEquals(204, preflight.statusCode());
        assertEquals(ORIGIN, preflight.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
    }

    @Test
    @DisplayName("actual cross-origin calls carry CORS headers on 401s too, so the browser can read the error")
    void corsOnErrors() throws Exception {
        HttpResponse<String> response = send(request("/api/v1/auth/me").header("Origin", ORIGIN).GET().build());

        assertEquals(401, response.statusCode());
        assertEquals(ORIGIN, response.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
    }
}
