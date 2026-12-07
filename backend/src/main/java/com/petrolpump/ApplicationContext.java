package com.petrolpump;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.CorsConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.health.HealthController;
import com.petrolpump.middleware.CorsMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.middleware.SecurityHeadersMiddleware;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.health.DefaultHealthService;
import com.petrolpump.service.health.DiskSpaceHealthIndicator;
import com.petrolpump.service.health.HealthIndicator;
import com.petrolpump.service.health.HealthService;
import com.petrolpump.util.JsonCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * Composition root: the one place where the object graph is assembled - what a Spring
 * {@code ApplicationContext} does with annotations, done explicitly in plain Java.
 *
 * <p>Every component is created exactly once, in dependency order, and receives its
 * collaborators through its constructor. Nothing else in the code base calls {@code new} on
 * a service, repository or controller, so swapping an implementation (or a test double) is a
 * one-line change here.
 *
 * <pre>
 *  configuration ──> infrastructure (clock, JSON) ──> services ──> controllers
 *        └────────────────────────────────────────────> router ──> pipeline ──> HTTP server
 * </pre>
 *
 * <p>Closeable resources (the connection pool from Phase 6A) are registered with
 * {@link #manage} and closed in reverse creation order by {@link #close()}, because later
 * components may depend on earlier ones.
 */
public final class ApplicationContext implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ApplicationContext.class);

    private final Deque<AutoCloseable> managedResources = new ArrayDeque<>();
    private boolean closed;

    private final ApplicationInfo applicationInfo;
    private final ServerConfig serverConfig;
    private final CorsConfig corsConfig;
    private final Clock clock;
    private final JsonCodec jsonCodec;
    private final HealthService healthService;
    private final List<Controller> controllers;
    private final Router router;
    private final HttpPipeline pipeline;
    private final HttpServerApplication httpServer;

    public ApplicationContext(ApplicationProperties properties) {
        this(properties, Clock.systemDefaultZone());
    }

    /**
     * @param clock the application's single time source (tests pass a fixed clock)
     * @throws com.petrolpump.exception.ConfigurationException on invalid configuration; any
     *         resource opened before the failure is closed first
     */
    public ApplicationContext(ApplicationProperties properties, Clock clock) {
        Objects.requireNonNull(properties, "properties");
        try {
            // 1. Configuration: typed, validated, immutable.
            this.applicationInfo = ApplicationInfo.from(properties);
            this.serverConfig = ServerConfig.from(properties);
            this.corsConfig = CorsConfig.from(properties);

            // 2. Infrastructure shared by everything below.
            this.clock = Objects.requireNonNull(clock, "clock");
            this.jsonCodec = JsonCodec.defaultCodec();

            // 3. Services (Phase 6A adds: DataSource -> repositories -> services).
            this.healthService = new DefaultHealthService(applicationInfo, clock, healthIndicators());

            // 4. Web layer.
            this.controllers = List.of(new HealthController(healthService));
            this.router = buildRouter(controllers);
            this.pipeline = buildPipeline(router, corsConfig, jsonCodec, clock);
            this.httpServer = new HttpServerApplication(serverConfig, pipeline);
        } catch (RuntimeException e) {
            // A half-built context must not leak what it already opened.
            closeManagedResources(e);
            throw e;
        }
        log.debug("Application context ready: {} controllers, {} routes", controllers.size(), router.routes().size());
    }

    private static List<HealthIndicator> healthIndicators() {
        return List.of(new DiskSpaceHealthIndicator(Path.of("."), DiskSpaceHealthIndicator.DEFAULT_THRESHOLD_BYTES));
    }

    private static Router buildRouter(List<Controller> controllers) {
        Router.Builder routes = Router.builder();
        controllers.forEach(controller -> controller.registerRoutes(routes));
        return routes.build();
    }

    /**
     * Global middleware order matters - the first is the outermost: request context (id, MDC,
     * access log) sees the final status of everything below it; security headers cover every
     * response including CORS preflights and errors; CORS answers preflights before routing.
     */
    private static HttpPipeline buildPipeline(Router router, CorsConfig corsConfig, JsonCodec jsonCodec, Clock clock) {
        return HttpPipeline.builder(router)
                .globalMiddleware(new RequestContextMiddleware())
                .globalMiddleware(new SecurityHeadersMiddleware())
                .globalMiddleware(new CorsMiddleware(corsConfig))
                .jsonCodec(jsonCodec)
                .clock(clock)
                .build();
    }

    /**
     * Registers a resource to be closed with the context and returns it, so creation and
     * registration are one expression: {@code DataSource ds = manage(createPool(config));}
     */
    <T extends AutoCloseable> T manage(T resource) {
        managedResources.push(Objects.requireNonNull(resource, "resource"));
        return resource;
    }

    /**
     * Closes managed resources in reverse creation order. Idempotent. If several fail, the
     * first failure is thrown and the others are attached as suppressed exceptions, so none is
     * lost and every resource still gets its chance to close.
     */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        RuntimeException failure = closeManagedResources(null);
        if (failure != null) {
            throw failure;
        }
    }

    private RuntimeException closeManagedResources(RuntimeException primary) {
        RuntimeException failure = primary;
        while (!managedResources.isEmpty()) {
            AutoCloseable resource = managedResources.pop();
            try {
                resource.close();
            } catch (Exception e) {
                log.warn("Failed to close {}", resource, e);
                if (failure == null) {
                    failure = new IllegalStateException("Failed to close application resources", e);
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        return failure == primary ? null : failure;
    }

    public ApplicationInfo applicationInfo() {
        return applicationInfo;
    }

    public ServerConfig serverConfig() {
        return serverConfig;
    }

    public CorsConfig corsConfig() {
        return corsConfig;
    }

    public Clock clock() {
        return clock;
    }

    public JsonCodec jsonCodec() {
        return jsonCodec;
    }

    public HealthService healthService() {
        return healthService;
    }

    public List<Controller> controllers() {
        return controllers;
    }

    public Router router() {
        return router;
    }

    public HttpPipeline pipeline() {
        return pipeline;
    }

    public HttpServerApplication httpServer() {
        return httpServer;
    }
}
