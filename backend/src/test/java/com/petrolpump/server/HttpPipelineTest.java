package com.petrolpump.server;

import com.petrolpump.exception.AccessDeniedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpPipelineTest {

    private final Router router = Router.builder()
            .get("/api/v1/items/{id}", request -> ServerResponse.ok("item", "{\"id\":" + request.pathParamAsId("id") + "}"))
            .get("/api/v1/secret", request -> {
                throw new AccessDeniedException("no");
            })
            .build();

    private static ServerRequest request(String method, String uri) {
        return new ServerRequest(new FakeHttpExchange(method, uri), 100);
    }

    private static String code(ServerResponse response) {
        return assertInstanceOf(ServerResponse.ErrorBody.class, response.body()).code();
    }

    /** Global middleware that stamps every response it sees. */
    private static final Middleware STAMP = (request, next) -> next.proceed(request).withHeader("X-Stamp", "yes");

    @Test
    @DisplayName("routes to the handler")
    void routes() {
        ServerResponse response = HttpPipeline.builder(router).build().handle(request("GET", "/api/v1/items/5"));

        assertEquals(200, response.status());
    }

    @Test
    @DisplayName("errors from routing and handlers flow back through global middleware as responses")
    void errorsPassThroughGlobalMiddleware() {
        HttpPipeline pipeline = HttpPipeline.builder(router).globalMiddleware(STAMP).build();

        ServerResponse notFound = pipeline.handle(request("GET", "/api/v1/nothing"));
        ServerResponse denied = pipeline.handle(request("GET", "/api/v1/secret"));
        ServerResponse badMethod = pipeline.handle(request("DELETE", "/api/v1/items/5"));
        ServerResponse unsupported = pipeline.handle(request("TRACE", "/api/v1/items/5"));

        assertEquals(404, notFound.status());
        assertEquals("ROUTE_NOT_FOUND", code(notFound));
        assertEquals("yes", notFound.headers().get("X-Stamp"));
        assertEquals(403, denied.status());
        assertEquals("yes", denied.headers().get("X-Stamp"));
        assertEquals(405, badMethod.status());
        assertEquals("GET, HEAD", badMethod.headers().get("Allow"));
        assertEquals("yes", badMethod.headers().get("X-Stamp"));
        assertEquals(501, unsupported.status());
    }

    @Test
    @DisplayName("global middleware runs before routing; route middleware runs after, with the route bound")
    void middlewarePhases() {
        List<String> seen = new ArrayList<>();
        HttpPipeline pipeline = HttpPipeline.builder(router)
                .globalMiddleware((request, next) -> {
                    seen.add("global route=" + request.route().isPresent());
                    return next.proceed(request);
                })
                .routeMiddleware((request, next) -> {
                    seen.add("route " + request.route().orElseThrow() + " id=" + request.pathParam("id"));
                    return next.proceed(request);
                })
                .build();

        pipeline.handle(request("GET", "/api/v1/items/5"));

        assertEquals(List.of("global route=false", "route GET /api/v1/items/{id} id=5"), seen);
    }

    @Test
    @DisplayName("route middleware is skipped when no route matches")
    void routeMiddlewareSkippedOn404() {
        List<String> seen = new ArrayList<>();
        HttpPipeline pipeline = HttpPipeline.builder(router)
                .routeMiddleware((request, next) -> {
                    seen.add("route");
                    return next.proceed(request);
                })
                .build();

        assertEquals(404, pipeline.handle(request("GET", "/api/v1/nothing")).status());
        assertTrue(seen.isEmpty());
    }

    @Test
    @DisplayName("a failing global middleware still produces an error response")
    void failingGlobalMiddleware() {
        HttpPipeline pipeline = HttpPipeline.builder(router)
                .globalMiddleware((request, next) -> {
                    throw new IllegalStateException("filter bug");
                })
                .build();

        ServerResponse response = pipeline.handle(request("GET", "/api/v1/items/5"));

        assertEquals(500, response.status());
        assertEquals("INTERNAL_ERROR", code(response));
    }
}
