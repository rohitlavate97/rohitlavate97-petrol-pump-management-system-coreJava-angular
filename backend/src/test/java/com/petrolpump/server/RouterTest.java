package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouterTest {

    private static final RequestHandler LIST = request -> ServerResponse.ok("list", "[]");
    private static final RequestHandler GET_ONE = request -> ServerResponse.ok("one", "{}");
    private static final RequestHandler LOW_STOCK = request -> ServerResponse.ok("low", "[]");
    private static final RequestHandler CREATE = request -> ServerResponse.created("created", "{}", "/x/1");
    private static final RequestHandler DELETE = request -> ServerResponse.noContent();

    private final Router router = Router.builder()
            .get("/api/v1/fuel-tanks", LIST)
            .post("/api/v1/fuel-tanks", CREATE)
            .get("/api/v1/fuel-tanks/{id}", GET_ONE)
            .delete("/api/v1/fuel-tanks/{id}", DELETE)
            .get("/api/v1/fuel-tanks/low-stock", LOW_STOCK)   // registered after {id} on purpose
            .build();

    private RouteMatch resolve(HttpMethod method, String path) {
        return router.resolve(method, RequestPath.segments(path));
    }

    @Test
    @DisplayName("matches method and path, extracting path parameters")
    void found() {
        RouteMatch.Found match = assertInstanceOf(RouteMatch.Found.class, resolve(HttpMethod.GET, "/api/v1/fuel-tanks/7"));

        assertSame(GET_ONE, match.route().handler());
        assertEquals(Map.of("id", "7"), match.pathParams());
    }

    @Test
    @DisplayName("same path, different methods dispatch to different handlers")
    void methodDispatch() {
        assertSame(LIST, ((RouteMatch.Found) resolve(HttpMethod.GET, "/api/v1/fuel-tanks")).route().handler());
        assertSame(CREATE, ((RouteMatch.Found) resolve(HttpMethod.POST, "/api/v1/fuel-tanks")).route().handler());
    }

    @Test
    @DisplayName("a literal segment wins over a variable regardless of registration order")
    void literalBeatsVariable() {
        RouteMatch.Found match = assertInstanceOf(RouteMatch.Found.class,
                resolve(HttpMethod.GET, "/api/v1/fuel-tanks/low-stock"));

        assertSame(LOW_STOCK, match.route().handler());
    }

    @Test
    @DisplayName("a method only the variable route supports still reaches it")
    void variableRouteForOtherMethod() {
        RouteMatch.Found match = assertInstanceOf(RouteMatch.Found.class,
                resolve(HttpMethod.DELETE, "/api/v1/fuel-tanks/low-stock"));

        assertSame(DELETE, match.route().handler());
        assertEquals("low-stock", match.pathParams().get("id"));
    }

    @Test
    @DisplayName("known path with wrong method gives 405 with the allowed methods")
    void methodNotAllowed() {
        RouteMatch.MethodNotAllowed result = assertInstanceOf(RouteMatch.MethodNotAllowed.class,
                resolve(HttpMethod.PUT, "/api/v1/fuel-tanks"));

        assertEquals(Set.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST), result.allowed());
        assertEquals("GET, HEAD, POST", result.allowHeader());
    }

    @Test
    @DisplayName("HEAD falls back to the GET route")
    void headFallback() {
        RouteMatch.Found match = assertInstanceOf(RouteMatch.Found.class, resolve(HttpMethod.HEAD, "/api/v1/fuel-tanks/3"));

        assertSame(GET_ONE, match.route().handler());
    }

    @Test
    @DisplayName("HEAD without any GET route is 405")
    void headWithoutGet() {
        Router postOnly = Router.builder().post("/login", CREATE).build();

        RouteMatch.MethodNotAllowed result = assertInstanceOf(RouteMatch.MethodNotAllowed.class,
                postOnly.resolve(HttpMethod.HEAD, RequestPath.segments("/login")));

        assertEquals("POST", result.allowHeader());
    }

    @Test
    @DisplayName("unknown paths are 404, including deeper or shorter paths and empty segments")
    void notFound() {
        assertInstanceOf(RouteMatch.NotFound.class, resolve(HttpMethod.GET, "/api/v1/unknown"));
        assertInstanceOf(RouteMatch.NotFound.class, resolve(HttpMethod.GET, "/api/v1/fuel-tanks/7/extra"));
        assertInstanceOf(RouteMatch.NotFound.class, resolve(HttpMethod.GET, "/api/v1"));
        assertInstanceOf(RouteMatch.NotFound.class, resolve(HttpMethod.GET, "/api/v1/fuel-tanks//"));
    }

    @Test
    @DisplayName("trailing slash resolves to the same route")
    void trailingSlash() {
        assertSame(LIST, ((RouteMatch.Found) resolve(HttpMethod.GET, "/api/v1/fuel-tanks/")).route().handler());
    }

    @Test
    @DisplayName("duplicate method + shape is rejected at registration, naming both routes")
    void duplicateRejected() {
        Router.Builder builder = Router.builder().get("/api/v1/tanks/{id}", GET_ONE);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> builder.get("/api/v1/tanks/{tankId}", GET_ONE));

        assertTrue(ex.getMessage().contains("/api/v1/tanks/{tankId}"));
        assertTrue(ex.getMessage().contains("/api/v1/tanks/{id}"));
    }

    @Test
    @DisplayName("same template with different methods is fine")
    void sameTemplateDifferentMethods() {
        Router r = Router.builder().get("/a/{id}", GET_ONE).put("/a/{id}", GET_ONE).patch("/a/{id}", GET_ONE).build();

        assertEquals(3, r.routes().size());
    }

    @Test
    @DisplayName("malformed template fails at registration")
    void malformedTemplate() {
        assertThrows(IllegalArgumentException.class, () -> Router.builder().get("api/no-slash", LIST));
    }

    @Test
    @DisplayName("routes() preserves registration order and is unmodifiable")
    void routesView() {
        assertEquals("GET /api/v1/fuel-tanks", router.routes().get(0).toString());
        assertThrows(UnsupportedOperationException.class, () -> router.routes().clear());
    }
}
