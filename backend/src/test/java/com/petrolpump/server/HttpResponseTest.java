package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpResponseTest {

    @Test
    @DisplayName("factories set status and body kind")
    void factories() {
        assertEquals(200, HttpResponse.ok("ok", "{}").status());
        assertTrue(HttpResponse.ok("ok", "{}").body() instanceof HttpResponse.SuccessBody);
        assertEquals(204, HttpResponse.noContent().status());
        assertTrue(HttpResponse.noContent().body() instanceof HttpResponse.EmptyBody);
        assertEquals(new HttpResponse.ErrorBody("X", "m"), HttpResponse.error(409, "X", "m").body());
    }

    @Test
    @DisplayName("created sets the Location header")
    void created() {
        HttpResponse response = HttpResponse.created("done", "{\"id\":7}", "/api/v1/things/7");

        assertEquals(201, response.status());
        assertEquals("/api/v1/things/7", response.headers().get("Location"));
    }

    @Test
    @DisplayName("withHeader returns a new instance and leaves the original unchanged")
    void withHeader() {
        HttpResponse original = HttpResponse.error(405, "METHOD_NOT_ALLOWED", "no");
        HttpResponse withAllow = original.withHeader("Allow", "GET, HEAD");

        assertEquals("GET, HEAD", withAllow.headers().get("Allow"));
        assertTrue(original.headers().isEmpty());
    }

    @Test
    @DisplayName("headers are defensively copied and unmodifiable")
    void immutableHeaders() {
        Map<String, String> headers = new HashMap<>(Map.of("A", "1"));
        HttpResponse response = new HttpResponse(200, headers, new HttpResponse.EmptyBody());
        headers.put("B", "2");

        assertEquals(1, response.headers().size());
        assertThrows(UnsupportedOperationException.class, () -> response.headers().put("C", "3"));
    }

    @Test
    @DisplayName("invalid combinations are rejected")
    void invalid() {
        assertThrows(IllegalArgumentException.class, () -> new HttpResponse(99, Map.of(), new HttpResponse.EmptyBody()));
        assertThrows(IllegalArgumentException.class,
                () -> new HttpResponse(204, Map.of(), new HttpResponse.SuccessBody("x", null)));
    }
}
