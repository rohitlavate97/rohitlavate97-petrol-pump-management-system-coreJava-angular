package com.petrolpump.server;

import com.petrolpump.dto.health.HealthResponse;
import com.petrolpump.util.JsonCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResponseWriterTest {

    /** 2026-11-16 10:00:00 in India: timestamps are rendered in the clock's zone. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-16T04:30:00.789Z"), ZoneOffset.ofHoursMinutes(5, 30));

    private final ResponseWriter writer = new ResponseWriter(JsonCodec.defaultCodec(), CLOCK);

    private FakeHttpExchange write(String method, ServerResponse response) throws IOException {
        FakeHttpExchange exchange = new FakeHttpExchange(method, "/api/v1/health");
        writer.write(exchange, response);
        return exchange;
    }

    @Test
    @DisplayName("health response JSON is byte-for-byte the documented contract")
    void healthContract() throws IOException {
        FakeHttpExchange exchange = write("GET", ServerResponse.ok("Service is healthy",
                new HealthResponse("UP", "Petrol Pump Management System", "0.1.0", "DEV", 12, java.util.List.of())));

        assertEquals(200, exchange.getResponseCode());
        assertEquals("{\"success\":true,\"message\":\"Service is healthy\",\"data\":{\"status\":\"UP\","
                + "\"application\":\"Petrol Pump Management System\",\"version\":\"0.1.0\",\"environment\":\"DEV\","
                + "\"uptimeSeconds\":12,\"components\":[]},\"timestamp\":\"2026-11-16T10:00:00+05:30\"}", exchange.responseBodyAsString());
        assertEquals("application/json; charset=UTF-8", exchange.getResponseHeaders().getFirst("Content-Type"));
        assertEquals((long) exchange.responseBodyAsString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length,
                exchange.declaredLength());
    }

    @Test
    @DisplayName("error response includes status and path from the exchange")
    void errorEnvelope() throws IOException {
        FakeHttpExchange exchange = write("GET", ServerResponse.error(404, "ROUTE_NOT_FOUND", "No endpoint"));

        assertEquals("{\"success\":false,\"message\":\"No endpoint\",\"error\":{\"code\":\"ROUTE_NOT_FOUND\","
                + "\"status\":404,\"path\":\"/api/v1/health\"},\"timestamp\":\"2026-11-16T10:00:00+05:30\"}",
                exchange.responseBodyAsString());
    }

    @Test
    @DisplayName("HEAD sends headers only; 204 sends neither body nor Content-Type")
    void noBody() throws IOException {
        FakeHttpExchange head = write("HEAD", ServerResponse.ok("ok", null));
        FakeHttpExchange noContent = write("DELETE", ServerResponse.noContent());

        assertEquals(-1L, head.declaredLength());
        assertEquals("", head.responseBodyAsString());
        assertEquals("application/json; charset=UTF-8", head.getResponseHeaders().getFirst("Content-Type"));
        assertEquals(204, noContent.getResponseCode());
        assertNull(noContent.getResponseHeaders().getFirst("Content-Type"));
    }

    @Test
    @DisplayName("response headers are copied")
    void headers() throws IOException {
        FakeHttpExchange exchange = write("POST", ServerResponse.created("created", null, "/api/v1/things/9")
                .withHeader("X-Request-Id", "abc"));

        assertEquals("/api/v1/things/9", exchange.getResponseHeaders().getFirst("Location"));
        assertEquals("abc", exchange.getResponseHeaders().getFirst("X-Request-Id"));
    }

    @Test
    @DisplayName("data Jackson cannot serialize becomes a 500 INTERNAL_ERROR, keeping other headers")
    void unserializableData() throws IOException {
        FakeHttpExchange exchange = write("GET", ServerResponse.ok("oops", new Object()).withHeader("X-Request-Id", "r-1"));

        assertEquals(500, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("\"code\":\"INTERNAL_ERROR\""));
        assertEquals("r-1", exchange.getResponseHeaders().getFirst("X-Request-Id"));
    }
}
