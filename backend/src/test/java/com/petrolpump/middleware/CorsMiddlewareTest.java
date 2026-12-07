package com.petrolpump.middleware;

import com.petrolpump.config.CorsConfig;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorsMiddlewareTest {

    private static final String APP = "http://localhost:4200";
    private static final String EVIL = "https://evil.example";

    private final CorsMiddleware middleware = new CorsMiddleware(new CorsConfig(Set.of(APP),
            CorsConfig.DEFAULT_METHODS, CorsConfig.DEFAULT_ALLOWED_HEADERS, CorsConfig.DEFAULT_EXPOSED_HEADERS, true, 600));

    private final AtomicBoolean reachedHandler = new AtomicBoolean();

    private ServerResponse call(FakeHttpExchange exchange) throws Exception {
        return middleware.handle(new ServerRequest(exchange, 10), r -> {
            reachedHandler.set(true);
            return ServerResponse.ok("ok", null);
        });
    }

    private static FakeHttpExchange preflight(String origin, String method, String headers) {
        FakeHttpExchange exchange = new FakeHttpExchange("OPTIONS", "/api/v1/sales")
                .withRequestHeader("Origin", origin)
                .withRequestHeader("Access-Control-Request-Method", method);
        return headers == null ? exchange : exchange.withRequestHeader("Access-Control-Request-Headers", headers);
    }

    @Test
    @DisplayName("requests without Origin pass through untouched")
    void noOrigin() throws Exception {
        ServerResponse response = call(new FakeHttpExchange("GET", "/api/v1/sales"));

        assertTrue(reachedHandler.get());
        assertNull(response.headers().get("Access-Control-Allow-Origin"));
    }

    @Test
    @DisplayName("valid preflight is answered with 204 without reaching the handler")
    void validPreflight() throws Exception {
        ServerResponse response = call(preflight(APP, "POST", "authorization, content-type, idempotency-key"));

        assertFalse(reachedHandler.get());
        assertEquals(204, response.status());
        assertEquals(APP, response.headers().get("Access-Control-Allow-Origin"));
        assertTrue(response.headers().get("Access-Control-Allow-Methods").contains("POST"));
        assertTrue(response.headers().get("Access-Control-Allow-Headers").contains("Authorization"));
        assertEquals("600", response.headers().get("Access-Control-Max-Age"));
        assertEquals("true", response.headers().get("Access-Control-Allow-Credentials"));
        assertEquals("Origin", response.headers().get("Vary"));
    }

    @Test
    @DisplayName("preflight from an unknown origin, or for a disallowed method or header, is 403")
    void rejectedPreflights() throws Exception {
        for (FakeHttpExchange exchange : new FakeHttpExchange[] {
                preflight(EVIL, "GET", null), preflight(APP, "TRACE", null), preflight(APP, "GET", "X-Debug-Mode")}) {
            ServerResponse response = call(exchange);

            assertEquals(403, response.status());
            assertEquals("CORS_REJECTED", assertInstanceOf(ServerResponse.ErrorBody.class, response.body()).code());
            assertNull(response.headers().get("Access-Control-Allow-Origin"));
        }
        assertFalse(reachedHandler.get());
    }

    @Test
    @DisplayName("actual request from an allowed origin gets CORS headers")
    void allowedActualRequest() throws Exception {
        ServerResponse response = call(new FakeHttpExchange("GET", "/api/v1/sales").withRequestHeader("Origin", APP));

        assertTrue(reachedHandler.get());
        assertEquals(APP, response.headers().get("Access-Control-Allow-Origin"));
        assertEquals("true", response.headers().get("Access-Control-Allow-Credentials"));
        assertEquals("X-Request-Id, Location", response.headers().get("Access-Control-Expose-Headers"));
        assertEquals("Origin", response.headers().get("Vary"));
    }

    @Test
    @DisplayName("actual request from a disallowed origin is processed but gets no CORS headers")
    void disallowedActualRequest() throws Exception {
        ServerResponse response = call(new FakeHttpExchange("GET", "/api/v1/sales").withRequestHeader("Origin", EVIL));

        assertTrue(reachedHandler.get());
        assertNull(response.headers().get("Access-Control-Allow-Origin"));
        assertEquals("Origin", response.headers().get("Vary"));
    }

    @Test
    @DisplayName("plain OPTIONS without preflight headers goes to the router")
    void plainOptions() throws Exception {
        call(new FakeHttpExchange("OPTIONS", "/api/v1/sales").withRequestHeader("Origin", APP));

        assertTrue(reachedHandler.get());
    }
}
