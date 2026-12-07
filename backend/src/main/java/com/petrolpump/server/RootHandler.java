package com.petrolpump.server;

import com.petrolpump.exception.ApiException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The single JDK {@link HttpHandler} registered with the server (context {@code /}).
 *
 * <p>Per request it:
 * <ol>
 *   <li>recognizes the method ({@code 501} if unknown) and splits the path;</li>
 *   <li>resolves the route ({@code 404} / {@code 405} with {@code Allow});</li>
 *   <li>invokes the {@link RequestHandler} and writes its {@link ServerResponse};</li>
 *   <li>maps {@link ApiException} to its status and anything else to a generic {@code 500};</li>
 *   <li>always closes the exchange and logs one access line.</li>
 * </ol>
 * Middleware and a central exception mapper are inserted around step 3 in Phase 3B.
 */
public final class RootHandler implements HttpHandler {

    private static final Logger log = LoggerFactory.getLogger(RootHandler.class);

    private final Router router;
    private final int maxBodyBytes;

    public RootHandler(Router router, int maxBodyBytes) {
        this.router = Objects.requireNonNull(router, "router");
        this.maxBodyBytes = maxBodyBytes;
    }

    @Override
    public void handle(HttpExchange exchange) {
        long startNanos = System.nanoTime();
        String method = exchange.getRequestMethod();
        String rawPath = exchange.getRequestURI().getRawPath();
        try {
            ServerResponse response = respond(exchange, method, rawPath);
            HttpResponses.send(exchange, response);
        } catch (IOException e) {
            // Typically the client disconnected while we were writing; nothing left to send.
            log.debug("I/O error writing response for {} {}: {}", method, rawPath, e.getMessage());
        } finally {
            exchange.close();
            long millis = (System.nanoTime() - startNanos) / 1_000_000;
            log.info("{} {} -> {} ({} ms)", method, rawPath, exchange.getResponseCode(), millis);
        }
    }

    /** Produces the response; never throws, so the caller always has something to write. */
    private ServerResponse respond(HttpExchange exchange, String rawMethod, String rawPath) {
        try {
            Optional<HttpMethod> method = HttpMethod.from(rawMethod);
            if (method.isEmpty()) {
                return ServerResponse.error(501, "NOT_IMPLEMENTED", "Method " + rawMethod + " is not supported");
            }
            List<String> segments = RequestPath.segments(rawPath);
            return switch (router.resolve(method.get(), segments)) {
                case RouteMatch.Found(Route route, Map<String, String> params) ->
                        invoke(route, new ServerRequest(exchange, method.get(), params, maxBodyBytes));
                case RouteMatch.MethodNotAllowed notAllowed ->
                        ServerResponse.error(405, "METHOD_NOT_ALLOWED",
                                        "Method " + rawMethod + " is not allowed for " + exchange.getRequestURI().getPath())
                                .withHeader("Allow", notAllowed.allowHeader());
                case RouteMatch.NotFound() ->
                        ServerResponse.error(404, "ROUTE_NOT_FOUND",
                                "No endpoint for " + rawMethod + " " + exchange.getRequestURI().getPath());
            };
        } catch (ApiException e) {
            // Expected client error: no stack trace needed.
            log.debug("{} {} rejected: {} {}", rawMethod, rawPath, e.status(), e.getMessage());
            return ServerResponse.error(e.status(), e.errorCode(), e.getMessage());
        } catch (Exception e) {
            log.error("Unhandled error processing {} {}", rawMethod, rawPath, e);
            // Generic message: internal details (SQL, file paths, secrets) never reach the client.
            return ServerResponse.error(500, "INTERNAL_ERROR", "An unexpected error occurred");
        }
    }

    private static ServerResponse invoke(Route route, ServerRequest request) throws Exception {
        ServerResponse response = route.handler().handle(request);
        if (response == null) {
            throw new IllegalStateException("Handler for " + route + " returned null");
        }
        return response;
    }

}
