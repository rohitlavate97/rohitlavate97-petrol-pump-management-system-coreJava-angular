package com.petrolpump.controller.user;

import com.petrolpump.config.BootstrapAdminConfig;
import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.auth.AuthController;
import com.petrolpump.controller.auth.RefreshCookies;
import com.petrolpump.controller.auth.SessionController;
import com.petrolpump.entity.User;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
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
import com.petrolpump.service.bootstrap.AdminBootstrap;
import com.petrolpump.service.user.DefaultUserAdminService;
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
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** An operator's day over HTTP: bootstrap owner, appoint an admin, manage staff, permissions enforced. */
class UserAdminHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final String PASSWORD = "diesel tanker arrives at dawn";

    private HttpServerApplication app;
    private InMemoryUserRepository users;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.systemUTC();
        SecurityConfig security = new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5, Duration.ofMinutes(15));
        RefreshTokenConfig refresh = new RefreshTokenConfig(Duration.ofDays(7), false);
        users = new InMemoryUserRepository(clock);
        InMemoryRefreshTokenRepository refreshTokens = new InMemoryRefreshTokenRepository();
        PasswordHasher hasher = new PasswordHasher(4);
        PasswordPolicy policy = new PasswordPolicy();
        RecordingAuditLogger audit = new RecordingAuditLogger();
        JwtService jwt = new JwtService(security, clock);
        TransactionOperations tx = TransactionOperations.passThrough();

        new AdminBootstrap(Optional.of(new BootstrapAdminConfig("owner", "owner@pump.example", PASSWORD, "Station Owner")),
                users, hasher, policy, tx, audit).run();
        for (String name : new String[] {"admin.a", "ravi", "meera", "cust"}) {
            User user = new User(name, name + "@example.in", hasher.hash(PASSWORD), name);
            user.grant(name.equals("cust") ? RoleCode.CUSTOMER : RoleCode.EMPLOYEE);
            users.save(user);
        }

        SessionService sessions = new SessionService(new RefreshTokenService(refreshTokens, users, tx, audit, refresh, clock), jwt, security);
        Router.Builder routes = Router.builder();
        new AuthController(new DefaultRegistrationService(users, hasher, tx, audit), RegisterRequestValidator.create(policy),
                new DefaultLoginService(users, hasher, sessions, tx, audit, security, clock),
                new DefaultUserProfileService(users), new RefreshCookies(refresh)).registerRoutes(routes);
        new SessionController(sessions, new RefreshCookies(refresh)).registerRoutes(routes);
        new UserAdminController(new DefaultUserAdminService(users, refreshTokens, tx, audit, clock)).registerRoutes(routes);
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

    private HttpResponse<String> send(String method, String path, String json, String token, String cookie) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (cookie != null) {
            builder.header("Cookie", "ppms_refresh=" + cookie);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> login(String username) throws Exception {
        return send("POST", "/api/v1/auth/login", "{\"identifier\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}", null, null);
    }

    private static String token(HttpResponse<String> login) {
        Matcher matcher = Pattern.compile("\"accessToken\":\"([^\"]+)\"").matcher(login.body());
        assertTrue(matcher.find(), login.body());
        return matcher.group(1);
    }

    private long id(String username) {
        return users.findByUsername(username).orElseThrow().id();
    }

    @Test
    @DisplayName("the bootstrapped owner appoints an admin, who manages staff within limits")
    void operatorsDay() throws Exception {
        String owner = token(login("owner"));
        assertEquals(200, send("PUT", "/api/v1/users/" + id("admin.a") + "/roles", "{\"roles\":[\"ADMIN\"]}", owner, null).statusCode());

        String admin = token(login("admin.a"));   // a fresh token carries the new role
        HttpResponse<String> list = send("GET", "/api/v1/users?role=EMPLOYEE&sort=username,asc", null, admin, null);
        assertEquals(200, list.statusCode(), list.body());
        assertTrue(list.body().contains("\"totalItems\":2"), list.body());   // meera, ravi

        HttpResponse<String> promoted = send("PUT", "/api/v1/users/" + id("ravi") + "/roles",
                "{\"roles\":[\"EMPLOYEE\",\"MANAGER\"]}", admin, null);
        assertEquals(200, promoted.statusCode(), promoted.body());
        assertTrue(promoted.body().contains("\"roles\":[\"MANAGER\",\"EMPLOYEE\"]"), promoted.body());

        assertEquals(403, send("PATCH", "/api/v1/users/" + id("owner") + "/status", "{\"status\":\"LOCKED\"}", admin, null).statusCode(),
                "an ADMIN can't touch the SUPER_ADMIN");
        HttpResponse<String> self = send("PUT", "/api/v1/users/" + id("admin.a") + "/roles", "{\"roles\":[\"EMPLOYEE\"]}", admin, null);
        assertEquals(409, self.statusCode());
        assertTrue(self.body().contains("\"code\":\"SELF_MODIFICATION\""), self.body());
    }

    @Test
    @DisplayName("locking a user ends their session at once and blocks their next login")
    void lockEndsSession() throws Exception {
        HttpResponse<String> meeraLogin = login("meera");
        String cookie = meeraLogin.headers().firstValue("Set-Cookie").orElseThrow().replaceAll("^ppms_refresh=([^;]*);.*$", "$1");
        String owner = token(login("owner"));

        assertEquals(200, send("PATCH", "/api/v1/users/" + id("meera") + "/status", "{\"status\":\"LOCKED\"}", owner, null).statusCode());

        assertEquals(401, send("POST", "/api/v1/auth/refresh", null, null, cookie).statusCode(), "session revoked");
        assertEquals(401, login("meera").statusCode());
    }

    @Test
    @DisplayName("without USER_READ the user list is 403; without a token 401; unknown user 404")
    void accessRules() throws Exception {
        assertEquals(403, send("GET", "/api/v1/users", null, token(login("cust")), null).statusCode());
        assertEquals(401, send("GET", "/api/v1/users", null, null, null).statusCode());
        assertEquals(404, send("GET", "/api/v1/users/9999", null, token(login("owner")), null).statusCode());
    }
}
