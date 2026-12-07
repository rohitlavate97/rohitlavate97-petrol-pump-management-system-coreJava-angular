package com.petrolpump;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.exception.ConfigurationException;
import com.petrolpump.exception.DatabaseStartupException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Entry point and lifecycle owner. All wiring lives in {@link ApplicationContext}; this class
 * only starts and stops it.
 *
 * <p>Lifecycle: {@code NEW -> RUNNING -> STOPPED}. Not restartable: a stopped application has
 * closed its resources. Transitions use {@code compareAndSet}, so concurrent calls from the
 * main thread and the JVM shutdown-hook thread are safe.
 */
public final class PetrolPumpApplication {

    private static final Logger log = LoggerFactory.getLogger(PetrolPumpApplication.class);

    enum State { NEW, RUNNING, STOPPED }

    private final ApplicationContext context;
    private final AtomicReference<State> state = new AtomicReference<>(State.NEW);
    private volatile Instant startedAt;

    public PetrolPumpApplication(ApplicationContext context) {
        this.context = Objects.requireNonNull(context, "context");
    }

    /** Static factory: builds the whole application from resolved configuration. */
    public static PetrolPumpApplication fromProperties(ApplicationProperties properties) {
        return new PetrolPumpApplication(new ApplicationContext(properties));
    }

    /**
     * Starts the HTTP server. Its non-daemon dispatcher thread keeps the JVM alive after
     * {@code main} returns.
     *
     * @throws IllegalStateException if already started or stopped
     */
    public void start() {
        if (!state.compareAndSet(State.NEW, State.RUNNING)) {
            throw new IllegalStateException("Application cannot start from state " + state.get());
        }
        startedAt = Instant.now();
        ApplicationInfo info = context.applicationInfo();
        log.info("Starting {} v{} [{}] on Java {}", info.name(), info.version(), info.environment(), Runtime.version());
        log.info("Server configuration: {}", context.serverConfig());
        try {
            // Before serving requests: make sure the system can be administered.
            context.adminBootstrap().run();
            context.httpServer().start();
            // Background work starts only once the application actually serves requests.
            context.scheduledTasks().start();
        } catch (RuntimeException e) {
            state.set(State.STOPPED);
            context.close();
            throw e;
        }
        log.info("{} started in {} ms", info.name(), Duration.between(startedAt, Instant.now()).toMillis());
    }

    /** Idempotent: safe to call more than once, before start, and from the shutdown hook. */
    public void stop() {
        if (state.compareAndSet(State.RUNNING, State.STOPPED)) {
            context.httpServer().stop();
            context.close();
            log.info("Stopped {} after {} ms", context.applicationInfo().name(),
                    Duration.between(startedAt, Instant.now()).toMillis());
        } else if (state.compareAndSet(State.NEW, State.STOPPED)) {
            context.close();
        }
    }

    public boolean isRunning() {
        return state.get() == State.RUNNING;
    }

    State state() {
        return state.get();
    }

    /** Actual HTTP port (useful when configured with port 0). */
    public int port() {
        return context.httpServer().port();
    }

    public ApplicationContext context() {
        return context;
    }

    public ApplicationInfo applicationInfo() {
        return context.applicationInfo();
    }

    public ServerConfig serverConfig() {
        return context.serverConfig();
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
        } catch (DatabaseStartupException e) {
            log.error("Startup aborted: {}", e.getMessage());
            System.exit(1);
        } catch (UncheckedIOException e) {
            log.error("Startup aborted, {}: {}", e.getMessage(), e.getCause().getMessage());
            System.exit(1);
        }
    }
}
