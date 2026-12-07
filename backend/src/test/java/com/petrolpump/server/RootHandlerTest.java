package com.petrolpump.server;

import com.sun.net.httpserver.HttpHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RootHandlerTest {

    private static final HttpHandler OK = exchange ->
            HttpResponses.sendSuccess(exchange, 200, "ok", "{\"value\":1}");

    @Test
    @DisplayName("dispatches to the handler registered for the exact path")
    void dispatches() {
        FakeHttpExchange exchange = new FakeHttpExchange("GET", "/ping?x=1");

        new RootHandler(Map.of("/ping", OK)).handle(exchange);

        assertEquals(200, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("\"value\":1"));
        assertEquals("application/json; charset=UTF-8", exchange.getResponseHeaders().getFirst("Content-Type"));
    }

    @Test
    @DisplayName("unknown path gets 404 with the ROUTE_NOT_FOUND error envelope")
    void notFound() {
        FakeHttpExchange exchange = new FakeHttpExchange("GET", "/nope");

        new RootHandler(Map.of()).handle(exchange);

        assertEquals(404, exchange.getResponseCode());
        String body = exchange.responseBodyAsString();
        assertTrue(body.contains("\"success\":false"));
        assertTrue(body.contains("\"code\":\"ROUTE_NOT_FOUND\""));
        assertTrue(body.contains("\"path\":\"/nope\""));
    }

    @Test
    @DisplayName("handler exception becomes a 500 without leaking the exception message")
    void handlerFailure() {
        HttpHandler failing = exchange -> {
            throw new IllegalStateException("database password is hunter2");
        };
        FakeHttpExchange exchange = new FakeHttpExchange("GET", "/boom");

        new RootHandler(Map.of("/boom", failing)).handle(exchange);

        assertEquals(500, exchange.getResponseCode());
        assertTrue(exchange.responseBodyAsString().contains("INTERNAL_ERROR"));
        assertTrue(!exchange.responseBodyAsString().contains("hunter2"));
    }

    @Test
    @DisplayName("failure after headers were sent keeps the original status")
    void failureAfterHeadersSent() {
        HttpHandler halfDone = exchange -> {
            exchange.sendResponseHeaders(200, 0);
            throw new IllegalStateException("broke while streaming");
        };
        FakeHttpExchange exchange = new FakeHttpExchange("GET", "/half");

        new RootHandler(Map.of("/half", halfDone)).handle(exchange);

        assertEquals(200, exchange.getResponseCode());
    }

    @Test
    @DisplayName("the exchange is always closed, on success and on failure")
    void alwaysCloses() {
        FakeHttpExchange ok = new FakeHttpExchange("GET", "/ping");
        FakeHttpExchange failing = new FakeHttpExchange("GET", "/boom");
        RootHandler handler = new RootHandler(Map.of("/ping", OK, "/boom", exchange -> {
            throw new RuntimeException("x");
        }));

        handler.handle(ok);
        handler.handle(failing);

        assertTrue(ok.isClosed());
        assertTrue(failing.isClosed());
    }

    @Test
    @DisplayName("HEAD responses declare no body")
    void headHasNoBody() {
        FakeHttpExchange exchange = new FakeHttpExchange("HEAD", "/ping");

        new RootHandler(Map.of("/ping", OK)).handle(exchange);

        assertEquals(-1L, exchange.declaredLength());
        assertEquals("", exchange.responseBodyAsString());
    }
}
