package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RootHandlerTest {

    private static final int MAX_BODY = 64;

    record Item(long id, String q) {
    }

    record Created(int length) {
    }

    private final RootHandler handler = new RootHandler(HttpPipeline.builder(Router.builder()
            .get("/api/v1/items", request -> ServerResponse.ok("list", List.of()))
            .get("/api/v1/items/{id}", request -> ServerResponse.ok("one",
                    new Item(request.pathParamAsId("id"), request.queryParams().first("q").orElse(""))))
            .post("/api/v1/items", request -> ServerResponse.created("created",
                    new Created(request.bodyBytes().length), "/api/v1/items/1"))
            .delete("/api/v1/items/{id}", request -> ServerResponse.noContent())
            .get("/api/v1/boom", request -> {
                throw new IllegalStateException("database password is hunter2");
            })
            .get("/api/v1/bad", request -> {
                throw new BadRequestException("Nope");
            })
            .get("/api/v1/null", request -> null)
            .build()).build(), MAX_BODY);

    private FakeHttpExchange call(String method, String uri) {
        return call(new FakeHttpExchange(method, uri));
    }

    private FakeHttpExchange call(FakeHttpExchange exchange) {
        handler.handle(exchange);
        return exchange;
    }

    @Test
    @DisplayName("routes to the handler with path and query parameters")
    void routes() {
        FakeHttpExchange exchange = call("GET", "/api/v1/items/42?q=diesel");

        assertEquals(200, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("\"data\":{\"id\":42,\"q\":\"diesel\"}"));
        assertEquals("application/json; charset=UTF-8", exchange.getResponseHeaders().getFirst("Content-Type"));
    }

    @Test
    @DisplayName("201 carries the Location header")
    void created() {
        FakeHttpExchange exchange = call(new FakeHttpExchange("POST", "/api/v1/items", "{\"a\":1}"));

        assertEquals(201, exchange.getResponseCode());
        assertEquals("/api/v1/items/1", exchange.getResponseHeaders().getFirst("Location"));
        assertTrue(exchange.responseBodyAsString().contains("\"length\":7"));
    }

    @Test
    @DisplayName("204 has no body and no content type")
    void noContent() {
        FakeHttpExchange exchange = call("DELETE", "/api/v1/items/3");

        assertEquals(204, exchange.getResponseCode());
        assertEquals(-1L, exchange.declaredLength());
        assertEquals(null, exchange.getResponseHeaders().getFirst("Content-Type"));
    }

    @Test
    @DisplayName("unknown path is 404 ROUTE_NOT_FOUND")
    void notFound() {
        FakeHttpExchange exchange = call("GET", "/api/v1/nope");

        assertEquals(404, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("\"code\":\"ROUTE_NOT_FOUND\""));
        assertTrue(exchange.responseBodyAsString().contains("\"path\":\"/api/v1/nope\""));
    }

    @Test
    @DisplayName("wrong method is 405 with an Allow header")
    void methodNotAllowed() {
        FakeHttpExchange exchange = call("PUT", "/api/v1/items/3");

        assertEquals(405, exchange.getResponseCode());
        assertEquals("GET, HEAD, DELETE", exchange.getResponseHeaders().getFirst("Allow"));
        assertTrue(exchange.responseBodyAsString().contains("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("unknown method is 501")
    void unknownMethod() {
        FakeHttpExchange exchange = call("TRACE", "/api/v1/items");

        assertEquals(501, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("NOT_IMPLEMENTED"));
    }

    @Test
    @DisplayName("HEAD runs the GET handler but sends no body")
    void head() {
        FakeHttpExchange exchange = call("HEAD", "/api/v1/items");

        assertEquals(200, exchange.getResponseCode());
        assertEquals(-1L, exchange.declaredLength());
        assertEquals("", exchange.responseBodyAsString());
        assertEquals("application/json; charset=UTF-8", exchange.getResponseHeaders().getFirst("Content-Type"));
    }

    @Test
    @DisplayName("ApiException maps to its status; invalid id is 400")
    void apiExceptions() {
        assertEquals(400, call("GET", "/api/v1/bad").getResponseCode());
        FakeHttpExchange invalidId = call("GET", "/api/v1/items/abc");

        assertEquals(400, invalidId.getResponseCode());
        assertTrue(invalidId.responseBodyAsString().contains("BAD_REQUEST"));
    }

    @Test
    @DisplayName("oversized body is 413")
    void payloadTooLarge() {
        FakeHttpExchange exchange = call(new FakeHttpExchange("POST", "/api/v1/items", "x".repeat(MAX_BODY + 1)));

        assertEquals(413, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("PAYLOAD_TOO_LARGE"));
    }

    @Test
    @DisplayName("unexpected exception is a generic 500 without leaking details")
    void unexpected() {
        FakeHttpExchange exchange = call("GET", "/api/v1/boom");

        assertEquals(500, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("INTERNAL_ERROR"));
        assertFalse(exchange.responseBodyAsString().contains("hunter2"));
    }

    @Test
    @DisplayName("a handler returning null is treated as a server error")
    void nullResponse() {
        assertEquals(500, call("GET", "/api/v1/null").getResponseCode());
    }

    @Test
    @DisplayName("the exchange is always closed")
    void alwaysCloses() {
        assertTrue(call("GET", "/api/v1/items").isClosed());
        assertTrue(call("GET", "/api/v1/boom").isClosed());
        assertTrue(call("GET", "/api/v1/nope").isClosed());
    }
}
