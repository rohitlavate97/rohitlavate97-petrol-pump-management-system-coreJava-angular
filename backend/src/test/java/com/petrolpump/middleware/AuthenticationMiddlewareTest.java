package com.petrolpump.middleware;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.controller.Controller;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The middleware inside a real pipeline (route middleware needs a routed request). */
class AuthenticationMiddlewareTest {

    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final Instant T0 = Instant.parse("2026-11-25T04:30:00Z");
    private static final AuthenticatedUser ASHA = new AuthenticatedUser(7, "asha.k", Set.of(RoleCode.MANAGER));
    private static final SecurityConfig CONFIG =
            new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5, Duration.ofMinutes(15));

    private final JwtService jwt = new JwtService(CONFIG, Clock.fixed(T0, ZoneOffset.UTC));

    private final HttpPipeline pipeline = HttpPipeline.builder(Router.builder()
                    .publicGet("/api/v1/health", request -> ServerResponse.ok("up", null))
                    .get("/api/v1/auth/me", request -> ServerResponse.ok("me", Controller.principalOf(request).username()))
                    .get("/api/v1/broken", request -> ServerResponse.ok("x", Controller.principalOf(request)))
                    .build())
            .routeMiddleware(new AuthenticationMiddleware(jwt))
            .build();

    private ServerResponse call(String path, String authorization) {
        FakeHttpExchange exchange = new FakeHttpExchange("GET", path);
        if (authorization != null) {
            exchange.withRequestHeader("Authorization", authorization);
        }
        return pipeline.handle(new ServerRequest(exchange, 1024));
    }

    private static ServerResponse.ErrorBody error(ServerResponse response) {
        return assertInstanceOf(ServerResponse.ErrorBody.class, response.body());
    }

    @Test
    @DisplayName("public routes need no token")
    void publicRoute() {
        assertEquals(200, call("/api/v1/health", null).status());
        assertEquals(200, call("/api/v1/health", "Bearer garbage").status(), "a token on a public route is ignored");
    }

    @Test
    @DisplayName("a valid bearer token reaches the handler with the principal")
    void validToken() {
        String token = jwt.issue(ASHA).value();

        ServerResponse response = call("/api/v1/auth/me", "Bearer " + token);

        assertEquals(200, response.status());
        assertEquals("asha.k", assertInstanceOf(ServerResponse.SuccessBody.class, response.body()).data());
        assertEquals(200, call("/api/v1/auth/me", "bearer " + token).status(), "scheme is case-insensitive");
    }

    @Test
    @DisplayName("missing, malformed or invalid credentials: 401 UNAUTHENTICATED with WWW-Authenticate")
    void rejected() {
        for (String header : new String[] {null, "Basic YXNoYTpwdw==", "Bearer", "Bearer ", "Bearer a b", "garbage"}) {
            ServerResponse response = call("/api/v1/auth/me", header);

            assertEquals(401, response.status(), String.valueOf(header));
            assertEquals("UNAUTHENTICATED", error(response).code());
            assertEquals("Bearer", response.headers().get("WWW-Authenticate"));
        }
        assertEquals("UNAUTHENTICATED", error(call("/api/v1/auth/me", "Bearer not.a.jwt")).code());
    }

    @Test
    @DisplayName("an expired token is TOKEN_EXPIRED, so the client knows to refresh")
    void expired() {
        String token = new JwtService(CONFIG, Clock.fixed(T0.minus(Duration.ofHours(1)), ZoneOffset.UTC)).issue(ASHA).value();

        ServerResponse response = call("/api/v1/auth/me", "Bearer " + token);

        assertEquals(401, response.status());
        assertEquals("TOKEN_EXPIRED", error(response).code());
    }

    @Test
    @DisplayName("unknown paths are 404 even without a token (routing runs first)")
    void unknownPath() {
        assertEquals(404, call("/api/v1/nothing", null).status());
    }

    @Test
    @DisplayName("principalOf fails loudly where there is no principal - a programming error")
    void principalOfWithoutAuthentication() {
        HttpPipeline unprotected = HttpPipeline.builder(Router.builder()
                .publicGet("/api/v1/broken", request -> ServerResponse.ok("x", Controller.principalOf(request)))
                .build()).build();

        ServerResponse response = unprotected.handle(new ServerRequest(new FakeHttpExchange("GET", "/api/v1/broken"), 1024));

        assertEquals(500, response.status());
        assertThrows(IllegalStateException.class, () -> Controller.principalOf(
                new ServerRequest(new FakeHttpExchange("GET", "/x"), 10)));
    }
}
