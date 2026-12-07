package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.NotImplementedException;
import com.petrolpump.exception.PayloadTooLargeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerRequestTest {

    private static final Route ROUTE = new Route(HttpMethod.GET, PathTemplate.of("/x/{id}"), r -> ServerResponse.noContent());

    private static ServerRequest request(FakeHttpExchange exchange, int maxBody) {
        return new ServerRequest(exchange, maxBody);
    }

    private static ServerRequest routed(Map<String, String> params) {
        ServerRequest request = request(new FakeHttpExchange("GET", "/x"), 100);
        request.bindRoute(ROUTE, params);
        return request;
    }

    @Test
    @DisplayName("exposes method, raw and decoded path and query parameters")
    void basics() {
        ServerRequest request = request(new FakeHttpExchange("GET", "/api/v1/sup%20pliers?page=2&q=high%20speed"), 100);

        assertEquals(HttpMethod.GET, request.method());
        assertEquals("GET", request.rawMethod());
        assertEquals("/api/v1/sup pliers", request.path());
        assertEquals("/api/v1/sup%20pliers", request.rawPath());
        assertEquals(2, request.queryParams().intValue("page", 0));
        assertEquals(Optional.of("high speed"), request.queryParams().first("q"));
    }

    @Test
    @DisplayName("unsupported method only fails when method() is called")
    void lazyMethod() {
        ServerRequest request = request(new FakeHttpExchange("TRACE", "/x"), 100);

        assertEquals("TRACE", request.rawMethod());
        assertThrows(NotImplementedException.class, request::method);
    }

    @Test
    @DisplayName("route and path parameters are available after binding")
    void routeBinding() {
        ServerRequest request = routed(Map.of("id", "42", "bad", "abc", "zero", "0"));

        assertSame(ROUTE, request.route().orElseThrow());
        assertEquals("42", request.pathParam("id"));
        assertEquals(42L, request.pathParamAsId("id"));
        assertThrows(BadRequestException.class, () -> request.pathParamAsId("bad"));
        assertThrows(BadRequestException.class, () -> request.pathParamAsId("zero"));
        assertThrows(IllegalArgumentException.class, () -> request.pathParam("missing"));
    }

    @Test
    @DisplayName("before routing there is no route; binding twice is a bug")
    void bindingRules() {
        ServerRequest request = request(new FakeHttpExchange("GET", "/x"), 100);

        assertTrue(request.route().isEmpty());
        request.bindRoute(ROUTE, Map.of());
        assertThrows(IllegalStateException.class, () -> request.bindRoute(ROUTE, Map.of()));
    }

    @Test
    @DisplayName("typed attributes round-trip without casts")
    void attributes() {
        AttributeKey<String> requestId = AttributeKey.of("requestId", String.class);
        AttributeKey<Integer> attempts = AttributeKey.of("attempts", Integer.class);
        ServerRequest request = request(new FakeHttpExchange("GET", "/x"), 100);

        request.setAttribute(requestId, "abc");
        request.setAttribute(attempts, 3);

        assertEquals(Optional.of("abc"), request.attribute(requestId));
        assertEquals(Optional.of(3), request.attribute(attempts));
        assertEquals(Optional.empty(), request.attribute(AttributeKey.of("other", String.class)));
    }

    @Test
    @DisplayName("header lookup is case-insensitive")
    void headers() {
        ServerRequest request = request(new FakeHttpExchange("GET", "/x").withRequestHeader("X-Request-Id", "abc"), 100);

        assertEquals(Optional.of("abc"), request.header("x-request-id"));
        assertEquals(Optional.empty(), request.header("Authorization"));
    }

    @Test
    @DisplayName("reads the body as UTF-8 once and caches it")
    void body() {
        ServerRequest request = request(new FakeHttpExchange("POST", "/x", "{\"price\":\"₹105.50\"}"), 100);

        assertEquals("{\"price\":\"₹105.50\"}", request.bodyAsString());
        assertSame(request.bodyBytes(), request.bodyBytes());
    }

    @Test
    @DisplayName("body at exactly the limit is accepted, one byte over is rejected")
    void bodyLimit() {
        assertEquals(10, request(new FakeHttpExchange("POST", "/x", "0123456789"), 10).bodyBytes().length);
        assertThrows(PayloadTooLargeException.class,
                () -> request(new FakeHttpExchange("POST", "/x", "0123456789A"), 10).bodyBytes());
    }

    @Test
    @DisplayName("declared Content-Length over the limit is rejected")
    void declaredLengthTooLarge() {
        FakeHttpExchange exchange = new FakeHttpExchange("POST", "/x", "small").withRequestHeader("Content-Length", "5000000");

        assertThrows(PayloadTooLargeException.class, () -> request(exchange, 1000).bodyBytes());
    }

    @Test
    @DisplayName("non-numeric Content-Length is a 400")
    void invalidContentLength() {
        FakeHttpExchange exchange = new FakeHttpExchange("POST", "/x", "{}").withRequestHeader("Content-Length", "lots");

        assertThrows(BadRequestException.class, () -> request(exchange, 1000).bodyBytes());
    }
}
