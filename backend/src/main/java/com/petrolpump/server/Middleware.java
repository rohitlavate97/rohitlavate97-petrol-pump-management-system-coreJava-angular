package com.petrolpump.server;

/**
 * A step in the request pipeline that wraps everything after it
 * (chain of responsibility / "around" interceptor).
 *
 * <p>A middleware can:
 * <ul>
 *   <li>inspect or annotate the request, then call {@code next.proceed(request)};</li>
 *   <li>change the response on the way back (responses are immutable: return a modified copy);</li>
 *   <li>short-circuit by returning a response without calling {@code next} (e.g. CORS preflight).</li>
 * </ul>
 */
@FunctionalInterface
public interface Middleware {

    ServerResponse handle(ServerRequest request, Next next) throws Exception;

    /** The rest of the pipeline after this middleware. */
    @FunctionalInterface
    interface Next {
        ServerResponse proceed(ServerRequest request) throws Exception;
    }
}
