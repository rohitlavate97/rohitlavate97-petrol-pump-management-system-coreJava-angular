package com.petrolpump.server;

import com.petrolpump.exception.MethodNotAllowedException;
import com.petrolpump.exception.RouteNotFoundException;
import com.petrolpump.util.JsonCodec;

import java.time.Clock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The complete request-processing pipeline:
 *
 * <pre>
 *  global middleware (every request, before routing: request id, security headers, CORS)
 *    └─ exception boundary  ── any exception below becomes an error response here,
 *         │                    so it still flows back through the global middleware
 *         └─ routing        ── 404 / 405 / 501
 *              └─ route middleware (after routing, knows the route: authentication, authorization)
 *                   └─ handler
 * </pre>
 *
 * Immutable once built and shared by all request threads.
 */
public final class HttpPipeline {

    private final MiddlewareChain globalChain;
    private final Router router;
    private final MiddlewareChain routeChain;
    private final ExceptionMapper exceptionMapper;
    private final JsonCodec jsonCodec;
    private final Clock clock;

    private HttpPipeline(Builder builder) {
        this.globalChain = MiddlewareChain.of(builder.globalMiddleware);
        this.router = builder.router;
        this.routeChain = MiddlewareChain.of(builder.routeMiddleware);
        this.exceptionMapper = builder.exceptionMapper;
        this.jsonCodec = builder.jsonCodec;
        this.clock = builder.clock;
    }

    public static Builder builder(Router router) {
        return new Builder(router);
    }

    /** Never throws an {@link Exception}: every failure becomes an error response. */
    public ServerResponse handle(ServerRequest request) {
        try {
            return globalChain.execute(request, this::dispatchOrMapFailure);
        } catch (Exception e) {
            // Only reached if a global middleware itself fails.
            return exceptionMapper.toResponse(e, request);
        }
    }

    public Router router() {
        return router;
    }

    /** Codec used to read request bodies and write responses. */
    public JsonCodec jsonCodec() {
        return jsonCodec;
    }

    /** Clock for response timestamps. */
    public Clock clock() {
        return clock;
    }

    private ServerResponse dispatchOrMapFailure(ServerRequest request) {
        try {
            return dispatch(request);
        } catch (Exception e) {
            return exceptionMapper.toResponse(e, request);
        }
    }

    private ServerResponse dispatch(ServerRequest request) throws Exception {
        HttpMethod method = request.method();
        List<String> segments = RequestPath.segments(request.rawPath());
        return switch (router.resolve(method, segments)) {
            case RouteMatch.Found(Route route, Map<String, String> params) -> {
                request.bindRoute(route, params);
                yield routeChain.execute(request, routed -> invoke(route, routed));
            }
            case RouteMatch.MethodNotAllowed notAllowed ->
                    throw new MethodNotAllowedException(request.rawMethod(), request.path(), notAllowed.allowHeader());
            case RouteMatch.NotFound() -> throw new RouteNotFoundException(request.rawMethod(), request.path());
        };
    }

    private static ServerResponse invoke(Route route, ServerRequest request) throws Exception {
        ServerResponse response = route.handler().handle(request);
        if (response == null) {
            throw new IllegalStateException("Handler for " + route + " returned null");
        }
        return response;
    }

    /** Collects pipeline parts; use on the startup thread only. */
    public static final class Builder {

        private final Router router;
        private final List<Middleware> globalMiddleware = new ArrayList<>();
        private final List<Middleware> routeMiddleware = new ArrayList<>();
        private ExceptionMapper exceptionMapper = new ExceptionMapper();
        private JsonCodec jsonCodec = JsonCodec.defaultCodec();
        private Clock clock = Clock.systemDefaultZone();

        private Builder(Router router) {
            this.router = Objects.requireNonNull(router, "router");
        }

        /** Adds a global middleware; the first one added is the outermost. */
        public Builder globalMiddleware(Middleware middleware) {
            globalMiddleware.add(Objects.requireNonNull(middleware, "middleware"));
            return this;
        }

        /** Adds a middleware that runs after routing, only for matched routes. */
        public Builder routeMiddleware(Middleware middleware) {
            routeMiddleware.add(Objects.requireNonNull(middleware, "middleware"));
            return this;
        }

        public Builder exceptionMapper(ExceptionMapper mapper) {
            this.exceptionMapper = Objects.requireNonNull(mapper, "mapper");
            return this;
        }

        public Builder jsonCodec(JsonCodec codec) {
            this.jsonCodec = Objects.requireNonNull(codec, "codec");
            return this;
        }

        public Builder clock(Clock pipelineClock) {
            this.clock = Objects.requireNonNull(pipelineClock, "pipelineClock");
            return this;
        }

        public HttpPipeline build() {
            return new HttpPipeline(this);
        }
    }
}
