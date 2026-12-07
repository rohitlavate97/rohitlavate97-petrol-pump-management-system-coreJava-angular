package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerResponseTest {

    @Test
    @DisplayName("factories set status and body kind")
    void factories() {
        assertEquals(200, ServerResponse.ok("ok", "{}").status());
        assertTrue(ServerResponse.ok("ok", "{}").body() instanceof ServerResponse.SuccessBody);
        assertEquals(204, ServerResponse.noContent().status());
        assertTrue(ServerResponse.noContent().body() instanceof ServerResponse.EmptyBody);
        assertEquals(new ServerResponse.ErrorBody("X", "m"), ServerResponse.error(409, "X", "m").body());
    }

    @Test
    @DisplayName("created sets the Location header")
    void created() {
        ServerResponse response = ServerResponse.created("done", "{\"id\":7}", "/api/v1/things/7");

        assertEquals(201, response.status());
        assertEquals("/api/v1/things/7", response.headers().get("Location"));
    }

    @Test
    @DisplayName("withHeader returns a new instance and leaves the original unchanged")
    void withHeader() {
        ServerResponse original = ServerResponse.error(405, "METHOD_NOT_ALLOWED", "no");
        ServerResponse withAllow = original.withHeader("Allow", "GET, HEAD");

        assertEquals("GET, HEAD", withAllow.headers().get("Allow"));
        assertTrue(original.headers().isEmpty());
    }

    @Test
    @DisplayName("withHeaderIfAbsent keeps an existing value")
    void withHeaderIfAbsent() {
        ServerResponse response = ServerResponse.ok("ok", null).withHeader("Cache-Control", "max-age=60");

        assertEquals("max-age=60", response.withHeaderIfAbsent("Cache-Control", "no-store").headers().get("Cache-Control"));
        assertEquals("nosniff", response.withHeaderIfAbsent("X-Content-Type-Options", "nosniff")
                .headers().get("X-Content-Type-Options"));
    }

    @Test
    @DisplayName("headers are defensively copied and unmodifiable")
    void immutableHeaders() {
        Map<String, String> headers = new HashMap<>(Map.of("A", "1"));
        ServerResponse response = new ServerResponse(200, headers, new ServerResponse.EmptyBody());
        headers.put("B", "2");

        assertEquals(1, response.headers().size());
        assertThrows(UnsupportedOperationException.class, () -> response.headers().put("C", "3"));
    }

    @Test
    @DisplayName("invalid combinations are rejected")
    void invalid() {
        assertThrows(IllegalArgumentException.class, () -> new ServerResponse(99, Map.of(), new ServerResponse.EmptyBody()));
        assertThrows(IllegalArgumentException.class,
                () -> new ServerResponse(204, Map.of(), new ServerResponse.SuccessBody("x", null)));
    }
}
