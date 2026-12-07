package com.petrolpump.middleware;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.enums.Permission;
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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class AuthorizationMiddlewareTest {

    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final JwtService JWT = new JwtService(
            new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5, Duration.ofMinutes(15)), Clock.systemUTC());

    private static Router router() {
        return Router.builder()
                .get("/api/v1/users", Permission.USER_READ, request -> ServerResponse.ok("users", null))
                .patch("/api/v1/users/{id}/roles", Permission.PRIVILEGED_ROLE_ASSIGN, request -> ServerResponse.noContent())
                .get("/api/v1/auth/me", request -> ServerResponse.ok("me", null))
                .publicGet("/api/v1/health", request -> ServerResponse.ok("up", null))
                .build();
    }

    private final HttpPipeline pipeline = HttpPipeline.builder(router())
            .routeMiddleware(new AuthenticationMiddleware(JWT))
            .routeMiddleware(new AuthorizationMiddleware())
            .build();

    private ServerResponse call(HttpPipeline target, String method, String path, RoleCode... roles) {
        FakeHttpExchange exchange = new FakeHttpExchange(method, path);
        if (roles.length > 0) {
            exchange.withRequestHeader("Authorization",
                    "Bearer " + JWT.issue(new AuthenticatedUser(1, "user", Set.of(roles))).value());
        }
        return target.handle(new ServerRequest(exchange, 1024));
    }

    @Test
    @DisplayName("callers with the permission pass; without it: 403 ACCESS_DENIED")
    void permission() {
        assertEquals(200, call(pipeline, "GET", "/api/v1/users", RoleCode.MANAGER).status());

        ServerResponse denied = call(pipeline, "GET", "/api/v1/users", RoleCode.CUSTOMER);
        assertEquals(403, denied.status());
        assertEquals("ACCESS_DENIED", assertInstanceOf(ServerResponse.ErrorBody.class, denied.body()).code());
    }

    @Test
    @DisplayName("privileged role assignment: SUPER_ADMIN only, not ADMIN")
    void privileged() {
        assertEquals(204, call(pipeline, "PATCH", "/api/v1/users/4/roles", RoleCode.SUPER_ADMIN).status());
        assertEquals(403, call(pipeline, "PATCH", "/api/v1/users/4/roles", RoleCode.ADMIN).status());
    }

    @Test
    @DisplayName("routes without a permission need only authentication; public routes nothing")
    void noPermissionRequired() {
        assertEquals(200, call(pipeline, "GET", "/api/v1/auth/me", RoleCode.CUSTOMER).status());
        assertEquals(200, call(pipeline, "GET", "/api/v1/health").status());
    }

    @Test
    @DisplayName("anonymous callers get 401, not 403: authentication runs first")
    void anonymous() {
        assertEquals(401, call(pipeline, "GET", "/api/v1/users").status());
    }

    @Test
    @DisplayName("installed before authentication it fails closed (500), never open")
    void wrongOrder() {
        HttpPipeline misconfigured = HttpPipeline.builder(router())
                .routeMiddleware(new AuthorizationMiddleware())
                .routeMiddleware(new AuthenticationMiddleware(JWT))
                .build();

        assertEquals(500, call(misconfigured, "GET", "/api/v1/users", RoleCode.SUPER_ADMIN).status());
    }
}
