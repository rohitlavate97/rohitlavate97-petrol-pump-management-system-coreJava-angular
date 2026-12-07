package com.petrolpump.server;

import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;

/**
 * Lets tests in other packages run a handler against the package-private
 * {@link FakeHttpExchange} and inspect the outcome.
 */
public final class HttpResponsesTestSupport {

    public record Result(int status, String body, FakeHeaders headers) {
        public String header(String name) {
            return headers.first(name);
        }
    }

    /** Read-only view of response headers. */
    @FunctionalInterface
    public interface FakeHeaders {
        String first(String name);
    }

    private HttpResponsesTestSupport() {
    }

    public static Result call(HttpHandler handler, String method, String uri) throws IOException {
        FakeHttpExchange exchange = new FakeHttpExchange(method, uri);
        handler.handle(exchange);
        return new Result(exchange.getResponseCode(), exchange.responseBodyAsString(),
                name -> exchange.getResponseHeaders().getFirst(name));
    }
}
