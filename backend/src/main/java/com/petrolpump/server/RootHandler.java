package com.petrolpump.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/**
 * The single {@link HttpHandler} registered with the server (context {@code /}).
 *
 * <p>Responsibilities in Phase 2:
 * <ul>
 *   <li>dispatch by exact path to a registered handler, or answer {@code 404};</li>
 *   <li>turn any uncaught exception into a {@code 500} JSON response;</li>
 *   <li>always close the exchange, so a connection is never leaked;</li>
 *   <li>log one access line per request with status and duration.</li>
 * </ul>
 * Exact-path lookup is replaced by the {@code Router} (methods, path parameters) in Phase 3A.
 */
public final class RootHandler implements HttpHandler {

    private static final Logger log = LoggerFactory.getLogger(RootHandler.class);

    private final Map<String, HttpHandler> routes;

    public RootHandler(Map<String, HttpHandler> routes) {
        // Immutable copy: the map is read concurrently by every worker thread.
        this.routes = Map.copyOf(Objects.requireNonNull(routes, "routes"));
    }

    @Override
    public void handle(HttpExchange exchange) {
        long startNanos = System.nanoTime();
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();

        // Explicit finally instead of try-with-resources: a try-with-resources closes the
        // exchange BEFORE the catch block runs, which would make sending a 500 impossible.
        try {
            HttpHandler handler = routes.get(path);
            if (handler == null) {
                HttpResponses.sendError(exchange, 404, "ROUTE_NOT_FOUND", "No endpoint for " + method + " " + path);
            } else {
                handler.handle(exchange);
            }
        } catch (Exception e) {
            handleUnexpected(exchange, method, path, e);
        } finally {
            // close() releases the connection for keep-alive reuse even if the handler
            // forgot to close the response body or threw.
            exchange.close();
            long millis = (System.nanoTime() - startNanos) / 1_000_000;
            log.info("{} {} -> {} ({} ms)", method, path, exchange.getResponseCode(), millis);
        }
    }

    private static void handleUnexpected(HttpExchange exchange, String method, String path, Exception e) {
        log.error("Unhandled error processing {} {}", method, path, e);
        // getResponseCode() is -1 until headers are sent. Once they are, the status line
        // is on the wire and can no longer be changed - only the connection can be dropped.
        if (exchange.getResponseCode() != -1) {
            return;
        }
        try {
            HttpResponses.sendError(exchange, 500, "INTERNAL_ERROR", "An unexpected error occurred");
        } catch (IOException io) {
            log.debug("Could not send 500 response for {} {}: {}", method, path, io.getMessage());
        }
    }
}
