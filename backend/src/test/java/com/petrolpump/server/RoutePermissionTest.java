package com.petrolpump.server;

import com.petrolpump.enums.Permission;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RoutePermissionTest {

    private static final RequestHandler OK = request -> ServerResponse.noContent();

    private static Route resolve(Router router, HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route();
    }

    @Test
    @DisplayName("routes can require a permission; plain routes require none")
    void permissionMetadata() {
        Router router = Router.builder()
                .get("/api/v1/users", Permission.USER_READ, OK)
                .patch("/api/v1/users/{id}/status", Permission.USER_MANAGE, OK)
                .get("/api/v1/auth/me", OK)
                .build();

        assertEquals(Permission.USER_READ, resolve(router, HttpMethod.GET, "/api/v1/users").permission());
        assertEquals(Permission.USER_MANAGE, resolve(router, HttpMethod.PATCH, "/api/v1/users/4/status").permission());
        assertEquals(RouteAccess.AUTHENTICATED, resolve(router, HttpMethod.GET, "/api/v1/users").access());
        assertNull(resolve(router, HttpMethod.GET, "/api/v1/auth/me").permission());
        assertEquals(Permission.USER_READ, resolve(router, HttpMethod.HEAD, "/api/v1/users").permission(), "HEAD inherits");
    }

    @Test
    @DisplayName("a public route cannot require a permission (contradiction caught at startup)")
    void publicWithPermission() {
        assertThrows(IllegalArgumentException.class, () -> new Route(HttpMethod.GET, PathTemplate.of("/x"), OK,
                RouteAccess.PUBLIC, Permission.USER_READ));
    }

    @Test
    @DisplayName("conflicts are still detected for permission routes")
    void conflicts() {
        assertThrows(IllegalStateException.class, () -> Router.builder()
                .get("/api/v1/users/{id}", Permission.USER_READ, OK)
                .get("/api/v1/users/{userId}", OK));
    }

    @Test
    @DisplayName("route listings show the required permission")
    void listing() {
        assertEquals("GET /api/v1/users [USER_READ]",
                new Route(HttpMethod.GET, PathTemplate.of("/api/v1/users"), OK, RouteAccess.AUTHENTICATED, Permission.USER_READ).toString());
    }
}
