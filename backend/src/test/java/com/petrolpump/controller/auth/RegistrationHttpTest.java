package com.petrolpump.controller.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.middleware.SecurityHeadersMiddleware;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.auth.DefaultRegistrationService;
import com.petrolpump.service.auth.LoginService;
import com.petrolpump.service.user.UserProfileService;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** Registration through the real HTTP pipeline, with the in-memory repository. */
class RegistrationHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String PASSWORD = "tanker arrives every tuesday";

    private HttpServerApplication app;
    private RecordingAuditLogger audit;
    private InMemoryUserRepository users;

    @BeforeEach
    void setUp() {
        users = new InMemoryUserRepository(Clock.systemUTC());
        audit = new RecordingAuditLogger();
        DefaultRegistrationService service = new DefaultRegistrationService(users, new PasswordHasher(4),
                TransactionOperations.passThrough(), audit);
        Router.Builder routes = Router.builder();
        new AuthController(service, RegisterRequestValidator.create(new PasswordPolicy()),
                mock(LoginService.class), mock(UserProfileService.class),
                new RefreshCookies(new RefreshTokenConfig(Duration.ofDays(7), false))).registerRoutes(routes);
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

    private HttpResponse<String> register(String json) throws Exception {
        return CLIENT.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + "/api/v1/auth/register"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .header("X-Request-Id", "reg-test-1")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String body(String username, String email, String password) {
        return "{\"username\":\"" + username + "\",\"email\":\"" + email + "\",\"password\":\"" + password
                + "\",\"fullName\":\"Asha Kulkarni\",\"phone\":\"9876543210\"}";
    }

    @Test
    @DisplayName("201 with Location and the public profile; no password or hash anywhere in the response")
    void registers() throws Exception {
        HttpResponse<String> response = register(body("Asha.K", "asha@example.in", PASSWORD));

        assertEquals(201, response.statusCode(), response.body());
        assertTrue(response.headers().firstValue("Location").orElse("").matches("/api/v1/users/\\d+"));
        assertTrue(response.body().contains("\"username\":\"asha.k\""), response.body());
        assertTrue(response.body().contains("\"roles\":[\"CUSTOMER\"]"), response.body());
        assertFalse(response.body().contains(PASSWORD));
        assertFalse(response.body().contains("$2a$"), "no password hash in the response");
        assertFalse(response.body().toLowerCase().contains("password"), response.body());
    }

    @Test
    @DisplayName("the audit row carries the request id of the HTTP call")
    void auditCorrelatesWithRequestId() throws Exception {
        register(body("asha.k", "asha@example.in", PASSWORD));

        assertEquals("reg-test-1", audit.events().get(0).metadata().requestId());
        assertEquals("127.0.0.1", audit.events().get(0).metadata().ipAddress());
    }

    @Test
    @DisplayName("422 lists every problem and never echoes the password")
    void validation() throws Exception {
        HttpResponse<String> response = register(body("1x", "nope", "password123"));

        assertEquals(422, response.statusCode());
        for (String field : new String[] {"username", "email", "password"}) {
            assertTrue(response.body().contains("\"field\":\"" + field + "\""), field + ": " + response.body());
        }
        assertFalse(response.body().contains("password123"), "rejected password must not be echoed: " + response.body());
    }

    @Test
    @DisplayName("409 for a username or e-mail that is already taken, in any case")
    void duplicates() throws Exception {
        register(body("asha.k", "asha@example.in", PASSWORD));

        HttpResponse<String> sameName = register(body("ASHA.K", "other@example.in", PASSWORD));
        HttpResponse<String> sameEmail = register(body("ravi", "ASHA@EXAMPLE.IN", PASSWORD));

        assertEquals(409, sameName.statusCode());
        assertTrue(sameName.body().contains("\"code\":\"DUPLICATE_RESOURCE\""));
        assertTrue(sameName.body().contains("username 'asha.k' already exists"), sameName.body());
        assertEquals(409, sameEmail.statusCode());
        assertEquals(1L, users.count());
    }
}
