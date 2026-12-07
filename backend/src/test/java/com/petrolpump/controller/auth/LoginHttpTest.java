package com.petrolpump.controller.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.entity.User;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Login through the real HTTP pipeline, with the in-memory repository and real JWTs. */
class LoginHttpTest {

    private static final RefreshTokenConfig REFRESH = new RefreshTokenConfig(Duration.ofDays(7), false);
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String PASSWORD = "tanker arrives every tuesday";

    private HttpServerApplication app;
    private JwtService jwt;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        SecurityConfig config = new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 3, Duration.ofMinutes(15));
        InMemoryUserRepository users = new InMemoryUserRepository(clock);
        PasswordHasher hasher = new PasswordHasher(4);
        RecordingAuditLogger audit = new RecordingAuditLogger();
        jwt = new JwtService(config, clock);
        User asha = new User("asha.k", "asha@example.in", hasher.hash(PASSWORD), "Asha Kulkarni");
        asha.grant(RoleCode.MANAGER);
        users.save(asha);

        Router.Builder routes = Router.builder();
        new AuthController(
                new DefaultRegistrationService(users, hasher, TransactionOperations.passThrough(), audit),
                RegisterRequestValidator.create(new PasswordPolicy()),
                new DefaultLoginService(users, hasher, new SessionService(new RefreshTokenService(
                        new InMemoryRefreshTokenRepository(), users, TransactionOperations.passThrough(), audit,
                        REFRESH, clock), jwt, config), TransactionOperations.passThrough(), audit, config, clock),
                new DefaultUserProfileService(users), new RefreshCookies(REFRESH)).registerRoutes(routes);
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1),
                HttpPipeline.builder(routes.build())
                        .globalMiddleware(new RequestContextMiddleware())
                        .globalMiddleware(new SecurityHeadersMiddleware())
                        .build());
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpResponse<String> login(String identifier, String password) throws Exception {
        String json = "{\"identifier\":\"" + identifier + "\",\"password\":\"" + password + "\"}";
        return CLIENT.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + "/api/v1/auth/login"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("200 with a verifiable bearer token, expiry and profile; responses are not cacheable")
    void success() throws Exception {
        HttpResponse<String> response = login("Asha.K", PASSWORD);

        assertEquals(200, response.statusCode(), response.body());
        Matcher token = Pattern.compile("\"accessToken\":\"([^\"]+)\"").matcher(response.body());
        assertTrue(token.find(), response.body());
        assertEquals("asha.k", jwt.verify(token.group(1)).username());
        assertTrue(response.body().contains("\"tokenType\":\"Bearer\""));
        assertTrue(response.body().contains("\"expiresIn\":900"));
        assertTrue(response.body().contains("\"roles\":[\"MANAGER\"]"));
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""));
        assertFalse(response.body().contains("$2a$"));
    }

    @Test
    @DisplayName("unknown user, wrong password and locked account all return the identical 401 body shape")
    void identicalFailures() throws Exception {
        HttpResponse<String> unknown = login("nobody", PASSWORD);
        HttpResponse<String> wrong = login("asha.k", "wrong password entirely");
        login("asha.k", "wrong password again!");
        login("asha.k", "wrong password thrice");   // threshold 3 -> locked
        HttpResponse<String> locked = login("asha.k", PASSWORD);

        for (HttpResponse<String> response : List.of(unknown, wrong, locked)) {
            assertEquals(401, response.statusCode());
            assertTrue(response.body().contains("\"code\":\"INVALID_CREDENTIALS\""), response.body());
            assertTrue(response.body().contains("\"message\":\"Invalid username or password\""), response.body());
            assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElse(""));
        }
    }

    @Test
    @DisplayName("a malformed body is 422; the password is never echoed")
    void validation() throws Exception {
        HttpResponse<String> response = login(" ", "x".repeat(1025));

        assertEquals(422, response.statusCode());
        assertFalse(response.body().contains("xxxxxxxxxx"), response.body());
    }
}
