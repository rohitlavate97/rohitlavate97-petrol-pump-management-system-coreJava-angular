package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.PayloadTooLargeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServerRequestTest {

    private static ServerRequest request(FakeHttpExchange exchange, Map<String, String> params, int maxBody) {
        return new ServerRequest(exchange, HttpMethod.valueOf(exchange.getRequestMethod()), params, maxBody);
    }

    @Test
    @DisplayName("exposes method, decoded path and query parameters")
    void basics() {
        ServerRequest request = request(new FakeHttpExchange("GET", "/api/v1/sales?page=2&q=high%20speed"), Map.of(), 100);

        assertEquals(HttpMethod.GET, request.method());
        assertEquals("/api/v1/sales", request.path());
        assertEquals(2, request.queryParams().intValue("page", 0));
        assertEquals(Optional.of("high speed"), request.queryParams().first("q"));
    }

    @Test
    @DisplayName("path parameters and positive ids")
    void pathParams() {
        ServerRequest request = request(new FakeHttpExchange("GET", "/x"), Map.of("id", "42", "bad", "abc", "zero", "0"), 100);

        assertEquals("42", request.pathParam("id"));
        assertEquals(42L, request.pathParamAsId("id"));
        assertThrows(BadRequestException.class, () -> request.pathParamAsId("bad"));
        assertThrows(BadRequestException.class, () -> request.pathParamAsId("zero"));
        assertThrows(IllegalArgumentException.class, () -> request.pathParam("missing"));
    }

    @Test
    @DisplayName("header lookup is case-insensitive")
    void headers() {
        ServerRequest request = request(new FakeHttpExchange("GET", "/x").withRequestHeader("X-Request-Id", "abc"), Map.of(), 100);

        assertEquals(Optional.of("abc"), request.header("x-request-id"));
        assertEquals(Optional.empty(), request.header("Authorization"));
    }

    @Test
    @DisplayName("reads the body as UTF-8 once and caches it")
    void body() {
        ServerRequest request = request(new FakeHttpExchange("POST", "/x", "{\"price\":\"₹105.50\"}"), Map.of(), 100);

        assertEquals("{\"price\":\"₹105.50\"}", request.bodyAsString());
        assertSame(request.bodyBytes(), request.bodyBytes());
    }

    @Test
    @DisplayName("body at exactly the limit is accepted, one byte over is rejected")
    void bodyLimit() {
        assertEquals(10, request(new FakeHttpExchange("POST", "/x", "0123456789"), Map.of(), 10).bodyBytes().length);
        assertThrows(PayloadTooLargeException.class,
                () -> request(new FakeHttpExchange("POST", "/x", "0123456789A"), Map.of(), 10).bodyBytes());
    }

    @Test
    @DisplayName("declared Content-Length over the limit is rejected before reading")
    void declaredLengthTooLarge() {
        FakeHttpExchange exchange = new FakeHttpExchange("POST", "/x", "small").withRequestHeader("Content-Length", "5000000");

        assertThrows(PayloadTooLargeException.class, () -> request(exchange, Map.of(), 1000).bodyBytes());
    }

    @Test
    @DisplayName("non-numeric Content-Length is a 400")
    void invalidContentLength() {
        FakeHttpExchange exchange = new FakeHttpExchange("POST", "/x", "{}").withRequestHeader("Content-Length", "lots");

        assertThrows(BadRequestException.class, () -> request(exchange, Map.of(), 1000).bodyBytes());
    }
}
