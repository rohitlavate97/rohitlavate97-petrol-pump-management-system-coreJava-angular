package com.petrolpump.controller.auth;

import com.petrolpump.config.PasswordResetConfig;
import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.entity.User;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.middleware.SecurityHeadersMiddleware;
import com.petrolpump.repository.auth.InMemoryPasswordResetTokenRepository;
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
import com.petrolpump.service.auth.PasswordService;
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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Password change, forgot and reset over HTTP with the full authentication stack. */
class PasswordHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String OLD = "tanker arrives every tuesday";
    private static final String NEW = "diesel price changes friday";

    private final List<String> links = new CopyOnWriteArrayList<>();
    private HttpServerApplication app;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        SecurityConfig security = new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5, Duration.ofMinutes(15));
        RefreshTokenConfig refresh = new RefreshTokenConfig(Duration.ofDays(7), false);
        InMemoryUserRepository users = new InMemoryUserRepository(clock);
        InMemoryRefreshTokenRepository refreshTokens = new InMemoryRefreshTokenRepository();
        PasswordHasher hasher = new PasswordHasher(4);
        PasswordPolicy policy = new PasswordPolicy();
        RecordingAuditLogger audit = new RecordingAuditLogger();
        JwtService jwt = new JwtService(security, clock);
        User asha = new User("asha.k", "asha@example.in", hasher.hash(OLD), "Asha Kulkarni");
        asha.grant(RoleCode.CUSTOMER);
        users.save(asha);
        SessionService sessions = new SessionService(new RefreshTokenService(refreshTokens, users,
                TransactionOperations.passThrough(), audit, refresh, clock), jwt, security);
        PasswordService passwords = new PasswordService(users, refreshTokens, new InMemoryPasswordResetTokenRepository(),
                hasher, policy, (user, link, expiresAt) -> links.add(link),
                new PasswordResetConfig(Duration.ofMinutes(30), "http://localhost:4200/reset-password",
                        PasswordResetConfig.Notifier.DISABLED),
                TransactionOperations.passThrough(), audit, clock);

        Router.Builder routes = Router.builder();
        RefreshCookies cookies = new RefreshCookies(refresh);
        new AuthController(new DefaultRegistrationService(users, hasher, TransactionOperations.passThrough(), audit),
                RegisterRequestValidator.create(policy),
                new DefaultLoginService(users, hasher, sessions, TransactionOperations.passThrough(), audit, security, clock),
                new DefaultUserProfileService(users), cookies).registerRoutes(routes);
        new SessionController(sessions, cookies).registerRoutes(routes);
        new PasswordController(passwords, cookies).registerRoutes(routes);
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

    private HttpResponse<String> post(String path, String json, String bearer, String cookie) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        if (cookie != null) {
            builder.header("Cookie", "ppms_refresh=" + cookie);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> login(String password) throws Exception {
        return post("/api/v1/auth/login", "{\"identifier\":\"asha.k\",\"password\":\"" + password + "\"}", null, null);
    }

    private static String group(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        assertTrue(matcher.find(), text);
        return matcher.group(1);
    }

    private static String accessToken(HttpResponse<String> login) {
        return group(Pattern.compile("\"accessToken\":\"([^\"]+)\""), login.body());
    }

    private static String refreshCookie(HttpResponse<String> login) {
        return group(Pattern.compile("ppms_refresh=([A-Za-z0-9_-]+);"), login.headers().firstValue("Set-Cookie").orElse(""));
    }

    @Test
    @DisplayName("change: 204, cookie cleared, old sessions dead, only the new password works")
    void change() throws Exception {
        HttpResponse<String> login = login(OLD);

        HttpResponse<String> change = post("/api/v1/auth/password/change",
                "{\"currentPassword\":\"" + OLD + "\",\"newPassword\":\"" + NEW + "\"}", accessToken(login), null);

        assertEquals(204, change.statusCode(), change.body());
        assertTrue(change.headers().firstValue("Set-Cookie").orElse("").contains("Max-Age=0"));
        assertEquals(401, post("/api/v1/auth/refresh", "", null, refreshCookie(login)).statusCode(), "old session revoked");
        assertEquals(401, login(OLD).statusCode());
        assertEquals(200, login(NEW).statusCode());
    }

    @Test
    @DisplayName("change requires authentication; a wrong current password is a 422 on that field")
    void changeRejected() throws Exception {
        String body = "{\"currentPassword\":\"wrong one entirely\",\"newPassword\":\"" + NEW + "\"}";

        assertEquals(401, post("/api/v1/auth/password/change", body, null, null).statusCode());
        HttpResponse<String> wrong = post("/api/v1/auth/password/change", body, accessToken(login(OLD)), null);
        assertEquals(422, wrong.statusCode());
        assertTrue(wrong.body().contains("\"field\":\"currentPassword\""), wrong.body());
        assertFalse(wrong.body().contains("wrong one entirely"), "never echoed");
    }

    @Test
    @DisplayName("forgot: the same response for a registered and an unknown e-mail; only the former gets a link")
    void forgotIsEnumerationSafe() throws Exception {
        HttpResponse<String> known = post("/api/v1/auth/password/forgot", "{\"email\":\"asha@example.in\"}", null, null);
        HttpResponse<String> unknown = post("/api/v1/auth/password/forgot", "{\"email\":\"nobody@example.in\"}", null, null);

        assertEquals(200, known.statusCode());
        assertEquals(known.statusCode(), unknown.statusCode());
        assertEquals(known.body().replaceAll("\"timestamp\":\"[^\"]+\"", ""),
                unknown.body().replaceAll("\"timestamp\":\"[^\"]+\"", ""), "identical apart from the timestamp");
        assertEquals(1, links.size());
    }

    @Test
    @DisplayName("reset with the emailed token: 204, works once, then the new password logs in")
    void reset() throws Exception {
        post("/api/v1/auth/password/forgot", "{\"email\":\"asha@example.in\"}", null, null);
        String token = links.get(0).substring(links.get(0).indexOf("token=") + "token=".length());
        String body = "{\"token\":\"" + token + "\",\"newPassword\":\"" + NEW + "\"}";

        HttpResponse<String> reset = post("/api/v1/auth/password/reset", body, null, null);
        HttpResponse<String> again = post("/api/v1/auth/password/reset", body, null, null);

        assertEquals(204, reset.statusCode(), reset.body());
        assertEquals(400, again.statusCode());
        assertTrue(again.body().contains("\"code\":\"INVALID_RESET_TOKEN\""), again.body());
        assertEquals(200, login(NEW).statusCode());
    }
}
