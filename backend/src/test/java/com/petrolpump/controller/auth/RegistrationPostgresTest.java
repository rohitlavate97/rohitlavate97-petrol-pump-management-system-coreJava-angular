package com.petrolpump.controller.auth;

import com.petrolpump.ApplicationContext;
import com.petrolpump.PetrolPumpApplication;
import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.DatabaseConfig;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.database.TestDatabases;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole application (real context, PostgreSQL, Flyway, HTTP) registering and logging in. Opt-in. */
@EnabledIfEnvironmentVariable(named = "PPMS_TEST_DB_URL", matches = "jdbc:postgresql://.+")
class RegistrationPostgresTest {

    private static final String PASSWORD = "tanker arrives every tuesday";

    private PetrolPumpApplication application;

    @BeforeEach
    void setUp() {
        DatabaseConfig db = TestDatabases.postgresFromEnvironment();
        ApplicationContext context = new ApplicationContext(ApplicationProperties.of(Map.ofEntries(
                Map.entry("app.name", "PPMS"), Map.entry("app.version", "test"), Map.entry("app.environment", "test"),
                Map.entry("server.host", "127.0.0.1"), Map.entry("server.port", "0"),
                Map.entry("server.thread-pool-size", "4"), Map.entry("server.queue-capacity", "20"),
                Map.entry("server.shutdown-grace-seconds", "0"), Map.entry("cors.allowed-origins", "http://localhost:4200"),
                Map.entry("db.url", db.url()), Map.entry("db.username", db.username()), Map.entry("db.password", db.password()),
                Map.entry("security.bcrypt-cost", "4"),
                Map.entry("security.jwt-secret", "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE="))), Clock.systemUTC(), new PostgresDatabaseFactory());
        context.jdbcTemplate().update("TRUNCATE users RESTART IDENTITY CASCADE");
        application = new PetrolPumpApplication(context);
        application.start();
    }

    @AfterEach
    void tearDown() {
        if (application != null) {
            application.context().jdbcTemplate().update("TRUNCATE users RESTART IDENTITY CASCADE");
            application.stop();
        }
    }

    private HttpResponse<String> register(String username, String email) throws Exception {
        String json = "{\"username\":\"" + username + "\",\"email\":\"" + email + "\",\"password\":\"" + PASSWORD
                + "\",\"fullName\":\"Asha Kulkarni\"}";
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + application.port() + "/api/v1/auth/register"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Request-Id", "pg-reg-1")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("registration writes the user, its CUSTOMER role and an audit row; duplicates are 409")
    void registersAgainstPostgres() throws Exception {
        HttpResponse<String> created = register("Asha.K", "asha@example.in");
        HttpResponse<String> duplicate = register("asha.k", "other@example.in");

        assertEquals(201, created.statusCode(), created.body());
        assertEquals(409, duplicate.statusCode(), duplicate.body());
        var jdbc = application.context().jdbcTemplate();
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM users"));
        assertEquals(1L, jdbc.queryForLong("""
                SELECT count(*) FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                 JOIN users u ON u.id = ur.user_id WHERE u.username = ? AND r.code = 'CUSTOMER'""", "asha.k"));
        assertEquals(1L, jdbc.queryForLong(
                "SELECT count(*) FROM audit_logs WHERE action = 'USER_REGISTERED' AND request_id = ? AND changes ->> 'username' = ?",
                "pg-reg-1", "asha.k"));
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE username = ?", (rs, row) -> rs.getString(1), "asha.k");
        assertTrue(hash.startsWith("$2a$04$"));
    }

    @Test
    @DisplayName("register, log in, call /auth/me, refresh and log out against PostgreSQL")
    void registerThenLogin() throws Exception {
        register("asha.k", "asha@example.in");

        HttpResponse<String> login = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + application.port() + "/api/v1/auth/login"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"identifier\":\"ASHA@EXAMPLE.IN\",\"password\":\"" + PASSWORD + "\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());

        assertEquals(200, login.statusCode(), login.body());
        assertTrue(login.body().contains("\"accessToken\":\""), login.body());
        String token = login.body().replaceAll("(?s).*\"accessToken\":\"([^\"]+)\".*", "$1");
        HttpResponse<String> me = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + application.port() + "/api/v1/auth/me"))
                .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> anonymous = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + application.port() + "/api/v1/auth/me")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, me.statusCode(), me.body());
        assertTrue(me.body().contains("\"username\":\"asha.k\""), me.body());
        assertEquals(401, anonymous.statusCode());

        // Session lifecycle with the refresh cookie: refresh rotates it, logout ends the session.
        String cookie = login.headers().firstValue("Set-Cookie").orElseThrow().replaceAll("^ppms_refresh=([^;]*);.*$", "$1");
        HttpResponse<String> refreshed = postWithCookie("/api/v1/auth/refresh", cookie);
        String rotated = refreshed.headers().firstValue("Set-Cookie").orElseThrow().replaceAll("^ppms_refresh=([^;]*);.*$", "$1");
        assertEquals(200, refreshed.statusCode(), refreshed.body());
        assertEquals(204, postWithCookie("/api/v1/auth/logout", rotated).statusCode());
        assertEquals(401, postWithCookie("/api/v1/auth/refresh", rotated).statusCode());
        assertEquals(1L, application.context().jdbcTemplate().queryForLong("SELECT count(*) FROM audit_logs WHERE action = 'LOGOUT'"));
        var jdbc = application.context().jdbcTemplate();
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM audit_logs WHERE action = 'LOGIN_SUCCEEDED'"));
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM users WHERE last_login_at IS NOT NULL"));
    }

    @Test
    @DisplayName("password change and forgot against PostgreSQL: sessions revoked, reset token stored")
    void passwordFlows() throws Exception {
        register("asha.k", "asha@example.in");
        HttpResponse<String> login = postJson("/api/v1/auth/login",
                "{\"identifier\":\"asha.k\",\"password\":\"" + PASSWORD + "\"}", null);
        String token = login.body().replaceAll("(?s).*\"accessToken\":\"([^\"]+)\".*", "$1");
        String cookie = login.headers().firstValue("Set-Cookie").orElseThrow().replaceAll("^ppms_refresh=([^;]*);.*$", "$1");

        HttpResponse<String> change = postJson("/api/v1/auth/password/change",
                "{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"diesel price changes friday\"}", token);
        HttpResponse<String> forgot = postJson("/api/v1/auth/password/forgot", "{\"email\":\"asha@example.in\"}", null);

        assertEquals(204, change.statusCode(), change.body());
        assertEquals(401, postWithCookie("/api/v1/auth/refresh", cookie).statusCode());
        assertEquals(200, forgot.statusCode());
        var jdbc = application.context().jdbcTemplate();
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM password_reset_tokens WHERE used_at IS NULL"));
        assertEquals(1L, jdbc.queryForLong("SELECT count(*) FROM audit_logs WHERE action = 'PASSWORD_CHANGED'"));
    }

    private HttpResponse<String> postJson(String path, String json, String bearer) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + application.port() + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (bearer != null) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postWithCookie(String path, String refreshToken) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + application.port() + path))
                .header("Cookie", "ppms_refresh=" + refreshToken)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
    }
}
