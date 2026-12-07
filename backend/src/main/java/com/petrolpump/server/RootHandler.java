package com.petrolpump.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;

/**
 * The single JDK {@link HttpHandler} registered with the server (context {@code /}): the
 * adapter between {@code com.sun.net.httpserver} and the {@link HttpPipeline}.
 *
 * <p>It wraps the exchange in a {@link ServerRequest}, runs the pipeline, writes the
 * resulting {@link ServerResponse}, and always closes the exchange. All decisions (routing,
 * errors, headers) live in the pipeline.
 */
public final class RootHandler implements HttpHandler {

    private static final Logger log = LoggerFactory.getLogger(RootHandler.class);

    private final HttpPipeline pipeline;
    private final int maxBodyBytes;
    private final ResponseWriter writer;

    public RootHandler(HttpPipeline pipeline, int maxBodyBytes) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.maxBodyBytes = maxBodyBytes;
        this.writer = new ResponseWriter(pipeline.jsonCodec(), pipeline.clock());
    }

    @Override
    public void handle(HttpExchange exchange) {
        long startNanos = System.nanoTime();
        ServerRequest request = new ServerRequest(exchange, maxBodyBytes, pipeline.jsonCodec());
        try {
            writer.write(exchange, pipeline.handle(request));
        } catch (IOException e) {
            // Typically the client disconnected while we were writing; nothing left to send.
            log.debug("I/O error writing response for {}: {}", request, e.getMessage());
        } finally {
            // close() releases the connection even if writing failed or an Error was thrown.
            exchange.close();
            long millis = (System.nanoTime() - startNanos) / 1_000_000;
            log.debug("{} -> {} written in {} ms", request, exchange.getResponseCode(), millis);
        }
    }
}
