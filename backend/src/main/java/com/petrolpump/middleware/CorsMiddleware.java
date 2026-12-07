package com.petrolpump.middleware;

import com.petrolpump.config.CorsConfig;
import com.petrolpump.server.ExceptionMapper;
import com.petrolpump.server.Middleware;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Implements the server side of CORS (Fetch standard).
 *
 * <ol>
 *   <li><b>No {@code Origin} header</b> - same-origin or non-browser client: pass through.</li>
 *   <li><b>Preflight</b> ({@code OPTIONS} + {@code Access-Control-Request-Method}): answered
 *       here without reaching the router - {@code 204} with the allowed methods/headers if the
 *       origin, method and headers are acceptable, otherwise {@code 403 CORS_REJECTED}.</li>
 *   <li><b>Actual request</b> from an allowed origin: processed normally, then the response is
 *       decorated with {@code Access-Control-Allow-Origin} etc. From a disallowed origin it is
 *       processed without CORS headers, so the browser refuses to expose the response to the
 *       calling page. (CORS protects browser users; it is not authentication.)</li>
 * </ol>
 *
 * <p>The allowed origin is echoed back, never {@code *}, and {@code Vary: Origin} tells caches
 * that the response differs per origin.
 *
 * <p>This middleware returns error responses instead of throwing: as a global middleware it
 * sits outside the exception boundary, and a returned response still passes through the outer
 * middleware (request id, security headers).
 */
public final class CorsMiddleware implements Middleware {

    private static final Logger log = LoggerFactory.getLogger(CorsMiddleware.class);

    private final CorsConfig config;

    public CorsMiddleware(CorsConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    @Override
    public ServerResponse handle(ServerRequest request, Next next) throws Exception {
        Optional<String> origin = request.header("Origin");
        if (origin.isEmpty()) {
            return next.proceed(request);
        }
        Optional<String> requestedMethod = request.header("Access-Control-Request-Method");
        if ("OPTIONS".equals(request.rawMethod()) && requestedMethod.isPresent()) {
            return preflight(request, origin.get(), requestedMethod.get());
        }

        ServerResponse response = next.proceed(request).withHeader("Vary", "Origin");
        if (!config.isOriginAllowed(origin.get())) {
            log.debug("CORS: origin {} not allowed for {}; no CORS headers added", origin.get(), request);
            return response;
        }
        response = response.withHeader("Access-Control-Allow-Origin", origin.get())
                .withHeader("Access-Control-Expose-Headers", String.join(", ", config.exposedHeaders()));
        return config.allowCredentials() ? response.withHeader("Access-Control-Allow-Credentials", "true") : response;
    }

    private ServerResponse preflight(ServerRequest request, String origin, String requestedMethod) {
        List<String> requestedHeaders = request.header("Access-Control-Request-Headers")
                .map(value -> Arrays.stream(value.split(",")).map(String::strip).filter(h -> !h.isEmpty()).toList())
                .orElse(List.of());

        if (!config.isOriginAllowed(origin)) {
            return rejected(request, "Origin " + origin + " is not allowed");
        }
        if (!config.isMethodAllowed(requestedMethod)) {
            return rejected(request, "Method " + requestedMethod + " is not allowed for cross-origin requests");
        }
        if (!config.areHeadersAllowed(requestedHeaders)) {
            return rejected(request, "Requested headers " + requestedHeaders + " are not all allowed");
        }

        ServerResponse response = ServerResponse.noContent()
                .withHeader("Access-Control-Allow-Origin", origin)
                .withHeader("Access-Control-Allow-Methods", String.join(", ", config.allowedMethods()))
                .withHeader("Access-Control-Allow-Headers", String.join(", ", config.allowedHeaders()))
                .withHeader("Access-Control-Max-Age", Long.toString(config.maxAgeSeconds()))
                .withHeader("Vary", "Origin");
        return config.allowCredentials() ? response.withHeader("Access-Control-Allow-Credentials", "true") : response;
    }

    private static ServerResponse rejected(ServerRequest request, String message) {
        log.debug("CORS preflight rejected for {}: {}", request, message);
        String requestId = request.attribute(ExceptionMapper.REQUEST_ID).orElse(null);
        return new ServerResponse(403, Map.of("Vary", "Origin"),
                new ServerResponse.ErrorBody("CORS_REJECTED", message, requestId, List.of()));
    }
}
