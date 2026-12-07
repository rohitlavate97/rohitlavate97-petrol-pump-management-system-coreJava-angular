package com.petrolpump.server;

import java.util.List;
import java.util.Objects;

/**
 * An immutable, ordered list of {@link Middleware}. The first middleware is the outermost:
 * it sees the request first and the response last.
 *
 * <pre>
 *   request  -> m1 -> m2 -> m3 -> terminal
 *   response <- m1 <- m2 <- m3 <-
 * </pre>
 */
public final class MiddlewareChain {

    private static final MiddlewareChain EMPTY = new MiddlewareChain(List.of());

    private final List<Middleware> middlewares;

    private MiddlewareChain(List<Middleware> middlewares) {
        this.middlewares = middlewares;
    }

    public static MiddlewareChain of(List<Middleware> middlewares) {
        return middlewares.isEmpty() ? EMPTY : new MiddlewareChain(List.copyOf(middlewares));
    }

    public static MiddlewareChain empty() {
        return EMPTY;
    }

    /** Runs the chain, ending in {@code terminal} if no middleware short-circuits. */
    public ServerResponse execute(ServerRequest request, Middleware.Next terminal) throws Exception {
        Objects.requireNonNull(terminal, "terminal");
        return proceed(0, request, terminal);
    }

    private ServerResponse proceed(int index, ServerRequest request, Middleware.Next terminal) throws Exception {
        if (index == middlewares.size()) {
            return terminal.proceed(request);
        }
        // The lambda captures index + 1: each middleware's "next" is the remainder of the chain.
        return middlewares.get(index).handle(request, nextRequest -> proceed(index + 1, nextRequest, terminal));
    }

    public int size() {
        return middlewares.size();
    }
}
