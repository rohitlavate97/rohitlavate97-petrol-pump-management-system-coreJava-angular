package com.petrolpump.server;

import com.petrolpump.config.ServerConfig;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;

/**
 * Owns the JDK {@link HttpServer} and its request executor.
 *
 * <p>Threads involved:
 * <ul>
 *   <li>the server's internal <em>dispatcher</em> thread accepts connections and parses
 *       request headers;</li>
 *   <li>the <em>executor</em> (platform pool or virtual threads) runs {@link RootHandler}
 *       for each exchange.</li>
 * </ul>
 * Not restartable: create a new instance to start again.
 */
public final class HttpServerApplication {

    private static final Logger log = LoggerFactory.getLogger(HttpServerApplication.class);

    /** Time given to the executor after the server has stopped, for stragglers. */
    private static final Duration EXECUTOR_DRAIN_TIMEOUT = Duration.ofSeconds(2);

    private final ServerConfig config;
    private final Map<String, HttpHandler> routes;
    private HttpServer server;
    private ExecutorService executor;

    public HttpServerApplication(ServerConfig config, Map<String, HttpHandler> routes) {
        this.config = Objects.requireNonNull(config, "config");
        this.routes = Map.copyOf(Objects.requireNonNull(routes, "routes"));
    }

    /**
     * Binds the port and starts serving. Synchronized with {@link #stop()} so start and
     * stop from different threads (main vs shutdown hook) never interleave.
     *
     * @throws UncheckedIOException if the port cannot be bound (e.g. already in use)
     */
    public synchronized void start() {
        if (server != null) {
            throw new IllegalStateException("HTTP server already started");
        }
        InetSocketAddress address = new InetSocketAddress(config.host(), config.port());
        try {
            server = HttpServer.create(address, config.backlog());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot bind HTTP server to " + address, e);
        }
        executor = ServerExecutors.create(config);
        server.createContext("/", new RootHandler(routes));
        server.setExecutor(executor);
        server.start();
        log.info("HTTP server listening on http://{}:{} ({} executor)",
                config.host(), port(), config.executorType().name().toLowerCase(Locale.ROOT));
    }

    /**
     * Graceful shutdown:
     * <ol>
     *   <li>{@code HttpServer.stop(n)} closes the listening socket (no new connections)
     *       and waits up to {@code n} seconds for in-flight exchanges to finish;</li>
     *   <li>the executor is then shut down, interrupting anything still running.</li>
     * </ol>
     */
    public synchronized void stop() {
        if (server == null) {
            return;
        }
        log.info("Stopping HTTP server (grace period {} s)", config.shutdownGraceSeconds());
        server.stop(config.shutdownGraceSeconds());
        ServerExecutors.shutdownGracefully(executor, EXECUTOR_DRAIN_TIMEOUT);
        server = null;
        executor = null;
        log.info("HTTP server stopped");
    }

    /** The bound port: the configured one, or the OS-assigned one when configured as 0. */
    public synchronized int port() {
        if (server == null) {
            throw new IllegalStateException("HTTP server is not running");
        }
        return server.getAddress().getPort();
    }

    public synchronized boolean isRunning() {
        return server != null;
    }
}
