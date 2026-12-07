package com.petrolpump.middleware;

import com.petrolpump.server.ExceptionMapper;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequestContextMiddlewareTest {

    private final RequestContextMiddleware middleware = new RequestContextMiddleware(() -> "generated-id");

    private static ServerRequest request(FakeHttpExchange exchange) {
        return new ServerRequest(exchange, 100);
    }

    @Test
    @DisplayName("generates an id when none is sent, stores it and echoes it")
    void generates() throws Exception {
        ServerRequest request = request(new FakeHttpExchange("GET", "/x"));

        ServerResponse response = middleware.handle(request, r -> ServerResponse.ok("ok", null));

        assertEquals("generated-id", response.headers().get("X-Request-Id"));
        assertEquals(Optional.of("generated-id"), request.attribute(ExceptionMapper.REQUEST_ID));
    }

    @Test
    @DisplayName("propagates a well-formed client id")
    void propagates() throws Exception {
        ServerRequest request = request(new FakeHttpExchange("GET", "/x").withRequestHeader("X-Request-Id", "web-7f3a.01"));

        ServerResponse response = middleware.handle(request, r -> ServerResponse.ok("ok", null));

        assertEquals("web-7f3a.01", response.headers().get("X-Request-Id"));
    }

    @Test
    @DisplayName("replaces malformed or oversized ids (log injection defense)")
    void rejectsMalformed() throws Exception {
        for (String bad : new String[] {"abc\r\n FAKE LOG LINE", "tab\there", "has space", "x".repeat(65), ""}) {
            ServerRequest request = request(new FakeHttpExchange("GET", "/x").withRequestHeader("X-Request-Id", bad));

            ServerResponse response = middleware.handle(request, r -> ServerResponse.ok("ok", null));

            assertEquals("generated-id", response.headers().get("X-Request-Id"));
        }
    }

    @Test
    @DisplayName("the id is in the MDC during the request and removed afterwards")
    void mdcLifecycle() throws Exception {
        AtomicReference<String> during = new AtomicReference<>();

        middleware.handle(request(new FakeHttpExchange("GET", "/x")), r -> {
            during.set(MDC.get(RequestContextMiddleware.MDC_KEY));
            return ServerResponse.ok("ok", null);
        });

        assertEquals("generated-id", during.get());
        assertNull(MDC.get(RequestContextMiddleware.MDC_KEY));
    }

    @Test
    @DisplayName("the MDC is cleaned up even when the rest of the pipeline throws")
    void mdcCleanedOnFailure() {
        assertThrows(IllegalStateException.class, () -> middleware.handle(request(new FakeHttpExchange("GET", "/x")), r -> {
            throw new IllegalStateException("boom");
        }));

        assertNull(MDC.get(RequestContextMiddleware.MDC_KEY));
    }

    @Test
    @DisplayName("the default generator produces UUIDs")
    void defaultGenerator() throws Exception {
        ServerResponse response = new RequestContextMiddleware()
                .handle(request(new FakeHttpExchange("GET", "/x")), r -> ServerResponse.ok("ok", null));

        assertEquals(36, response.headers().get("X-Request-Id").length());
    }
}
