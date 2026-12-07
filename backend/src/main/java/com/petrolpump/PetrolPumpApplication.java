package com.petrolpump;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.health.HealthHandler;
import com.petrolpump.exception.ConfigurationException;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Application entry point and lifecycle owner.
 *
 * <p>Dependencies are passed in through the constructor (manual dependency injection),
 * so the class can be created in tests without touching files or the environment.
 * Route registration moves into a dedicated composition root in Phase 5.
 */
public final class PetrolPumpApplication {

    private static final Logger log = LoggerFactory.getLogger(PetrolPumpApplication.class);

    private final ApplicationInfo applicationInfo;
    private final ServerConfig serverConfig;
    private final HttpServerApplication httpServer;

    // compareAndSet makes start/stop safe if called from several threads
    // (e.g. main thread and the JVM shutdown-hook thread at the same time).
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile Instant startedAt;

    public PetrolPumpApplication(ApplicationInfo applicationInfo, ServerConfig serverConfig) {
        this.applicationInfo = Objects.requireNonNull(applicationInfo, "applicationInfo");
        this.serverConfig = Objects.requireNonNull(serverConfig, "serverConfig");
        this.httpServer = new HttpServerApplication(serverConfig, HttpPipeline.builder(router(applicationInfo)).build());
    }

    /** Static factory: builds the application from resolved configuration. */
    public static PetrolPumpApplication fromProperties(ApplicationProperties properties) {
        return new PetrolPumpApplication(ApplicationInfo.from(properties), ServerConfig.from(properties));
    }

    private static Router router(ApplicationInfo applicationInfo) {
        return Router.builder()
                .get(HealthHandler.PATH, new HealthHandler(applicationInfo, Clock.systemUTC()))
                .build();
    }

    /**
     * Starts the HTTP server. The server's non-daemon dispatcher thread keeps the JVM
     * alive after {@code main} returns.
     */
    public void start() {
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("Application is already running");
        }
        startedAt = Instant.now();
        log.info("Starting {} v{} [{}] on Java {}",
                applicationInfo.name(), applicationInfo.version(),
                applicationInfo.environment(), Runtime.version());
        log.info("Server configuration: {}", serverConfig);
        try {
            httpServer.start();
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
        log.info("{} started in {} ms", applicationInfo.name(),
                Duration.between(startedAt, Instant.now()).toMillis());
    }

    /** Idempotent: safe to call more than once and from the shutdown hook. */
    public void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        httpServer.stop();
        long uptimeMillis = Duration.between(startedAt, Instant.now()).toMillis();
        log.info("Stopped {} after {} ms", applicationInfo.name(), uptimeMillis);
    }

    public boolean isRunning() {
        return running.get();
    }

    /** Actual HTTP port (useful when configured with port 0). */
    public int port() {
        return httpServer.port();
    }

    public ApplicationInfo applicationInfo() {
        return applicationInfo;
    }

    public ServerConfig serverConfig() {
        return serverConfig;
    }

    public static void main(String[] args) {
        try {
            PetrolPumpApplication application = fromProperties(ApplicationProperties.load());
            // The hook runs on Ctrl+C, SIGTERM (docker stop) or normal JVM exit.
            Runtime.getRuntime().addShutdownHook(new Thread(application::stop, "ppms-shutdown-hook"));
            application.start();
        } catch (ConfigurationException e) {
            log.error("Startup aborted, invalid configuration: {}", e.getMessage());
            System.exit(1);
        } catch (UncheckedIOException e) {
            log.error("Startup aborted, {}: {}", e.getMessage(), e.getCause().getMessage());
            System.exit(1);
        }
    }
}
