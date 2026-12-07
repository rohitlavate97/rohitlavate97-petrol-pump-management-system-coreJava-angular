package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteAccessTest {

    private static final RequestHandler OK = request -> ServerResponse.noContent();

    private static Route resolve(Router router, HttpMethod method, String path) {
        return ((RouteMatch.Found) router.resolve(method, RequestPath.segments(path))).route();
    }

    @Test
    @DisplayName("routes are authenticated unless explicitly registered as public")
    void secureByDefault() {
        Router router = Router.builder()
                .publicGet("/api/v1/health", OK)
                .publicPost("/api/v1/auth/login", OK)
                .get("/api/v1/auth/me", OK)
                .post("/api/v1/sales", OK)
                .route(HttpMethod.DELETE, "/api/v1/sales/{id}", OK)
                .build();

        assertTrue(resolve(router, HttpMethod.GET, "/api/v1/health").isPublic());
        assertTrue(resolve(router, HttpMethod.POST, "/api/v1/auth/login").isPublic());
        assertEquals(RouteAccess.AUTHENTICATED, resolve(router, HttpMethod.GET, "/api/v1/auth/me").access());
        assertFalse(resolve(router, HttpMethod.POST, "/api/v1/sales").isPublic());
        assertFalse(resolve(router, HttpMethod.DELETE, "/api/v1/sales/9").isPublic());
    }

    @Test
    @DisplayName("HEAD on a public GET route stays public")
    void headFallbackKeepsAccess() {
        Router router = Router.builder().publicGet("/api/v1/health", OK).build();

        assertTrue(resolve(router, HttpMethod.HEAD, "/api/v1/health").isPublic());
    }

    @Test
    @DisplayName("route listings show which routes are public")
    void toStringShowsAccess() {
        assertEquals("GET /api/v1/health (public)",
                new Route(HttpMethod.GET, PathTemplate.of("/api/v1/health"), OK, RouteAccess.PUBLIC).toString());
        assertEquals("GET /api/v1/auth/me", new Route(HttpMethod.GET, PathTemplate.of("/api/v1/auth/me"), OK).toString());
    }
}
