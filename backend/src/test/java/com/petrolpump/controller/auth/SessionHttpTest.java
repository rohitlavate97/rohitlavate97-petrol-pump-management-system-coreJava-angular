package com.petrolpump.controller.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.entity.User;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Login → refresh → logout over HTTP, the way a browser does it: the refresh token only in a cookie. */
class SessionHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String PASSWORD = "tanker arrives every tuesday";
    private static final Pattern COOKIE = Pattern.compile("ppms_refresh=([A-Za-z0-9_-]*);");

    private HttpServerApplication app;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        SecurityConfig security = new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5, Duration.ofMinutes(15));
        RefreshTokenConfig refresh = new RefreshTokenConfig(Duration.ofDays(7), true);
        InMemoryUserRepository users = new InMemoryUserRepository(clock);
        PasswordHasher hasher = new PasswordHasher(4);
        RecordingAuditLogger audit = new RecordingAuditLogger();
        JwtService jwt = new JwtService(security, clock);
        User asha = new User("asha.k", "asha@example.in", hasher.hash(PASSWORD), "Asha Kulkarni");
        asha.grant(RoleCode.CUSTOMER);
        users.save(asha);
        SessionService sessions = new SessionService(new RefreshTokenService(new InMemoryRefreshTokenRepository(), users,
                TransactionOperations.passThrough(), audit, refresh, clock), jwt, security);

        Router.Builder routes = Router.builder();
        new AuthController(new DefaultRegistrationService(users, hasher, TransactionOperations.passThrough(), audit),
                RegisterRequestValidator.create(new PasswordPolicy()),
                new DefaultLoginService(users, hasher, sessions, TransactionOperations.passThrough(), audit, security, clock),
                new DefaultUserProfileService(users), new RefreshCookies(refresh)).registerRoutes(routes);
        new SessionController(sessions, new RefreshCookies(refresh)).registerRoutes(routes);
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1),
                HttpPipeline.builder(routes.build())
                        .globalMiddleware(new RequestContextMiddleware())
                        .globalMiddleware(new SecurityHeadersMiddleware())
                        .routeMiddleware(new AuthenticationMiddleware(jwt))
                        .build());
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpResponse<String> post(String path, String cookie, String json) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (cookie != null) {
            builder.header("Cookie", "ppms_refresh=" + cookie);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String cookieValue(HttpResponse<String> response) {
        String header = response.headers().firstValue("Set-Cookie").orElseThrow(() -> new AssertionError("no Set-Cookie"));
        Matcher matcher = COOKIE.matcher(header);
        assertTrue(matcher.find(), header);
        return matcher.group(1);
    }

    private HttpResponse<String> login() throws Exception {
        return post("/api/v1/auth/login", null, "{\"identifier\":\"asha.k\",\"password\":\"" + PASSWORD + "\"}");
    }

    @Test
    @DisplayName("login sets a protected cookie; the refresh token never appears in the body")
    void loginSetsCookie() throws Exception {
        HttpResponse<String> response = login();

        String header = response.headers().firstValue("Set-Cookie").orElseThrow();
        assertTrue(header.contains("HttpOnly"), header);
        assertTrue(header.contains("Secure"), header);
        assertTrue(header.contains("SameSite=Strict"), header);
        assertTrue(header.contains("Path=/api/v1/auth"), header);
        assertTrue(header.contains("Max-Age=604800"), header);
        assertFalse(response.body().contains(cookieValue(response)), "refresh token must not be in the JSON body");
    }

    @Test
    @DisplayName("refresh returns a new access token and rotates the cookie")
    void refresh() throws Exception {
        String first = cookieValue(login());

        HttpResponse<String> refreshed = post("/api/v1/auth/refresh", first, "");

        assertEquals(200, refreshed.statusCode(), refreshed.body());
        assertTrue(refreshed.body().contains("\"accessToken\":\""), refreshed.body());
        assertTrue(refreshed.body().contains("\"username\":\"asha.k\""));
        assertNotEquals(first, cookieValue(refreshed));
    }

    @Test
    @DisplayName("replaying an old cookie after rotation logs everyone out of that session")
    void replay() throws Exception {
        String first = cookieValue(login());
        String second = cookieValue(post("/api/v1/auth/refresh", first, ""));

        assertEquals(401, post("/api/v1/auth/refresh", first, "").statusCode(), "replay is rejected");
        assertEquals(401, post("/api/v1/auth/refresh", second, "").statusCode(), "and the legitimate successor dies too");
    }

    @Test
    @DisplayName("no cookie: 401; logout always 204, clears the cookie and ends the session")
    void logout() throws Exception {
        assertEquals(401, post("/api/v1/auth/refresh", null, "").statusCode());
        String token = cookieValue(login());

        HttpResponse<String> logout = post("/api/v1/auth/logout", token, "");

        assertEquals(204, logout.statusCode());
        assertTrue(logout.headers().firstValue("Set-Cookie").orElse("").contains("Max-Age=0"));
        assertEquals(401, post("/api/v1/auth/refresh", token, "").statusCode());
        assertEquals(204, post("/api/v1/auth/logout", null, "").statusCode(), "idempotent, even without a cookie");
    }
}
