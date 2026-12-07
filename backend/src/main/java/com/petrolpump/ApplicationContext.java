package com.petrolpump;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.BootstrapAdminConfig;
import com.petrolpump.config.CorsConfig;
import com.petrolpump.config.DatabaseConfig;
import com.petrolpump.config.PasswordResetConfig;
import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.Controller;
import com.petrolpump.controller.auth.AuthController;
import com.petrolpump.controller.auth.PasswordController;
import com.petrolpump.controller.auth.RefreshCookies;
import com.petrolpump.controller.auth.SessionController;
import com.petrolpump.controller.dispenser.DispenserController;
import com.petrolpump.controller.fuel.FuelCategoryController;
import com.petrolpump.controller.health.HealthController;
import com.petrolpump.controller.maintenance.NozzleMaintenanceController;
import com.petrolpump.controller.nozzle.NozzleController;
import com.petrolpump.controller.purchasing.FuelPurchaseController;
import com.petrolpump.controller.purchasing.PurchaseOrderController;
import com.petrolpump.controller.purchasing.SupplierController;
import com.petrolpump.controller.reading.MeterReadingController;
import com.petrolpump.controller.sale.SaleController;
import com.petrolpump.controller.tank.FuelTankController;
import com.petrolpump.controller.tank.StockMovementController;
import com.petrolpump.controller.tank.TankCalibrationController;
import com.petrolpump.controller.user.UserAdminController;
import com.petrolpump.database.Database;
import com.petrolpump.database.DatabaseFactory;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.exception.ConfigurationException;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.CorsMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.middleware.SecurityHeadersMiddleware;
import com.petrolpump.repository.audit.JdbcAuditLogger;
import com.petrolpump.repository.auth.JdbcPasswordResetTokenRepository;
import com.petrolpump.repository.auth.JdbcRefreshTokenRepository;
import com.petrolpump.repository.dispenser.JdbcDispenserRepository;
import com.petrolpump.repository.fuel.JdbcFuelCategoryRepository;
import com.petrolpump.repository.fuel.JdbcFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.TransactionManager;
import com.petrolpump.repository.maintenance.JdbcNozzleMaintenanceRepository;
import com.petrolpump.repository.nozzle.JdbcFuelNozzleRepository;
import com.petrolpump.repository.purchasing.JdbcFuelPurchaseRepository;
import com.petrolpump.repository.purchasing.JdbcPurchaseOrderRepository;
import com.petrolpump.repository.purchasing.JdbcSupplierRepository;
import com.petrolpump.repository.reading.JdbcMeterReadingRepository;
import com.petrolpump.repository.reading.JdbcShiftRepository;
import com.petrolpump.repository.sale.JdbcCustomerRepository;
import com.petrolpump.repository.sale.JdbcSaleRepository;
import com.petrolpump.repository.tank.JdbcFuelTankRepository;
import com.petrolpump.repository.tank.JdbcStockLedgerRepository;
import com.petrolpump.repository.tank.JdbcTankCalibrationRepository;
import com.petrolpump.repository.user.JdbcUserRepository;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.scheduling.ScheduledTasks;
import com.petrolpump.scheduling.TokenCleanupJob;
import com.petrolpump.security.JwtService;
import com.petrolpump.security.PasswordHasher;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.service.auth.DefaultLoginService;
import com.petrolpump.service.auth.DefaultRegistrationService;
import com.petrolpump.service.auth.LoginService;
import com.petrolpump.service.auth.PasswordResetNotifier;
import com.petrolpump.service.auth.PasswordService;
import com.petrolpump.service.auth.RefreshTokenService;
import com.petrolpump.service.auth.RegistrationService;
import com.petrolpump.service.auth.SessionService;
import com.petrolpump.service.bootstrap.AdminBootstrap;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.dispenser.DispenserService;
import com.petrolpump.service.fuel.DefaultFuelCategoryService;
import com.petrolpump.service.fuel.FuelCategoryService;
import com.petrolpump.service.health.DatabaseHealthIndicator;
import com.petrolpump.service.health.DefaultHealthService;
import com.petrolpump.service.health.DiskSpaceHealthIndicator;
import com.petrolpump.service.health.HealthIndicator;
import com.petrolpump.service.health.HealthService;
import com.petrolpump.service.maintenance.DefaultNozzleMaintenanceService;
import com.petrolpump.service.maintenance.NozzleMaintenanceService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.nozzle.NozzleService;
import com.petrolpump.service.purchasing.DefaultFuelPurchaseService;
import com.petrolpump.service.purchasing.DefaultPurchaseOrderService;
import com.petrolpump.service.purchasing.DefaultSupplierService;
import com.petrolpump.service.purchasing.FuelPurchaseService;
import com.petrolpump.service.purchasing.PurchaseOrderService;
import com.petrolpump.service.purchasing.SupplierService;
import com.petrolpump.service.reading.DefaultMeterReadingService;
import com.petrolpump.service.reading.MeterReadingService;
import com.petrolpump.service.sale.DefaultSaleService;
import com.petrolpump.service.sale.SaleService;
import com.petrolpump.service.sale.payment.PaymentStrategies;
import com.petrolpump.service.sale.receipt.SaleReceiptFormatter;
import com.petrolpump.service.tank.DefaultFuelTankService;
import com.petrolpump.service.tank.DefaultStockMovementService;
import com.petrolpump.service.tank.DefaultTankCalibrationService;
import com.petrolpump.service.tank.FuelTankService;
import com.petrolpump.service.tank.StockMovementService;
import com.petrolpump.service.tank.TankCalibrationService;
import com.petrolpump.service.user.DefaultUserAdminService;
import com.petrolpump.service.user.DefaultUserProfileService;
import com.petrolpump.service.user.UserAdminService;
import com.petrolpump.service.user.UserProfileService;
import com.petrolpump.util.JsonCodec;
import com.petrolpump.validation.auth.RegisterRequestValidator;
import com.petrolpump.validation.dispenser.DispenserValidators;
import com.petrolpump.validation.maintenance.NozzleMaintenanceValidators;
import com.petrolpump.validation.purchasing.FuelPurchaseValidators;
import com.petrolpump.validation.purchasing.PurchaseOrderValidators;
import com.petrolpump.validation.sale.SaleValidators;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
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
 *  configuration ──> infrastructure (clock, JSON, database) ──> services ──> controllers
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
    private final DatabaseConfig databaseConfig;
    private final SecurityConfig securityConfig;
    private final RefreshTokenConfig refreshTokenConfig;
    private final PasswordResetConfig passwordResetConfig;
    private final Database database;
    private final TransactionManager transactionManager;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordHasher passwordHasher;
    private final PasswordPolicy passwordPolicy;
    private final UserRepository userRepository;
    private final AuditLogger auditLogger;
    private final RegistrationService registrationService;
    private final JwtService jwtService;
    private final SessionService sessionService;
    private final PasswordService passwordService;
    private final UserAdminService userAdminService;
    private final AdminBootstrap adminBootstrap;
    private final FuelCategoryService fuelCategoryService;
    private final FuelTankService fuelTankService;
    private final TankCalibrationService tankCalibrationService;
    private final StockMovementService stockMovementService;
    private final DispenserService dispenserService;
    private final NozzleService nozzleService;
    private final MeterReadingService meterReadingService;
    private final NozzleMaintenanceService nozzleMaintenanceService;
    private final SupplierService supplierService;
    private final PurchaseOrderService purchaseOrderService;
    private final FuelPurchaseService fuelPurchaseService;
    private final SaleService saleService;
    private final ScheduledTasks scheduledTasks;
    private final LoginService loginService;
    private final UserProfileService userProfileService;
    private final Clock clock;
    private final JsonCodec jsonCodec;
    private final HealthService healthService;
    private final List<Controller> controllers;
    private final Router router;
    private final HttpPipeline pipeline;
    private final HttpServerApplication httpServer;

    public ApplicationContext(ApplicationProperties properties) {
        this(properties, Clock.system(ApplicationInfo.timeZone(properties)), new PostgresDatabaseFactory());
    }

    /**
     * @param clock           the application's single time source (tests pass a fixed clock); its zone is
     *                        the business time zone that turns calendar dates into instants
     * @param databaseFactory how the database is opened (tests pass one that needs no PostgreSQL)
     * @throws com.petrolpump.exception.ConfigurationException on invalid configuration
     * @throws com.petrolpump.exception.DatabaseStartupException if the database is unusable;
     *         in both cases any resource opened before the failure is closed first
     */
    public ApplicationContext(ApplicationProperties properties, Clock clock, DatabaseFactory databaseFactory) {
        Objects.requireNonNull(properties, "properties");
        Objects.requireNonNull(databaseFactory, "databaseFactory");
        try {
            // 1. Configuration: typed, validated, immutable.
            this.applicationInfo = ApplicationInfo.from(properties);
            this.serverConfig = ServerConfig.from(properties);
            this.corsConfig = CorsConfig.from(properties);
            this.databaseConfig = DatabaseConfig.from(properties);
            this.securityConfig = SecurityConfig.from(properties, applicationInfo.environment());
            this.refreshTokenConfig = RefreshTokenConfig.from(properties, applicationInfo.environment());
            this.passwordResetConfig = PasswordResetConfig.from(properties, applicationInfo.environment());

            // 2. Infrastructure shared by everything below.
            this.clock = Objects.requireNonNull(clock, "clock");
            this.jsonCodec = JsonCodec.defaultCodec();
            // The pool is the first closeable resource: closed last, after everything using it.
            this.database = manage(databaseFactory.open(databaseConfig));
            // The transaction manager is the template's connection provider: repositories automatically
            // join a transaction a service has started on the same thread.
            this.transactionManager = new TransactionManager(database.dataSource());
            this.jdbcTemplate = new JdbcTemplate(transactionManager);
            this.passwordHasher = new PasswordHasher(securityConfig.bcryptCost());
            this.passwordPolicy = new PasswordPolicy();

            // 3. Repositories and services.
            this.userRepository = new JdbcUserRepository(jdbcTemplate, transactionManager, clock);
            this.auditLogger = new JdbcAuditLogger(jdbcTemplate, jsonCodec, clock);
            this.registrationService = new DefaultRegistrationService(userRepository, passwordHasher, transactionManager, auditLogger);
            this.jwtService = new JwtService(securityConfig, clock);
            JdbcRefreshTokenRepository refreshTokens = new JdbcRefreshTokenRepository(jdbcTemplate);
            JdbcPasswordResetTokenRepository resetTokens = new JdbcPasswordResetTokenRepository(jdbcTemplate);
            RefreshTokenService refreshTokenService = new RefreshTokenService(refreshTokens,
                    userRepository, transactionManager, auditLogger, refreshTokenConfig, clock);
            this.sessionService = new SessionService(refreshTokenService, jwtService, securityConfig);
            this.loginService = new DefaultLoginService(userRepository, passwordHasher, sessionService, transactionManager,
                    auditLogger, securityConfig, clock);
            this.userProfileService = new DefaultUserProfileService(userRepository);
            this.passwordService = new PasswordService(userRepository, refreshTokens, resetTokens, passwordHasher,
                    passwordPolicy, PasswordResetNotifier.from(passwordResetConfig), passwordResetConfig,
                    transactionManager, auditLogger, clock);

            this.userAdminService = new DefaultUserAdminService(userRepository, refreshTokens, transactionManager, auditLogger, clock);
            JdbcFuelCategoryRepository fuelCategories = new JdbcFuelCategoryRepository(jdbcTemplate, clock);
            this.fuelCategoryService = new DefaultFuelCategoryService(fuelCategories,
                    new JdbcFuelPriceHistoryRepository(jdbcTemplate), transactionManager, auditLogger, clock);
            JdbcFuelTankRepository fuelTanks = new JdbcFuelTankRepository(jdbcTemplate, clock);
            JdbcStockLedgerRepository stockLedger = new JdbcStockLedgerRepository(jdbcTemplate);
            this.fuelTankService = new DefaultFuelTankService(fuelTanks, stockLedger, fuelCategories, transactionManager,
                    auditLogger, clock);
            this.tankCalibrationService = new DefaultTankCalibrationService(fuelTanks,
                    new JdbcTankCalibrationRepository(jdbcTemplate), transactionManager, auditLogger);
            this.stockMovementService = new DefaultStockMovementService(fuelTanks, stockLedger, fuelCategories,
                    transactionManager, auditLogger, clock);
            JdbcDispenserRepository dispensers = new JdbcDispenserRepository(jdbcTemplate, clock);
            this.dispenserService = new DefaultDispenserService(dispensers, transactionManager, auditLogger);
            JdbcFuelNozzleRepository nozzles = new JdbcFuelNozzleRepository(jdbcTemplate, clock);
            this.nozzleService = new DefaultNozzleService(nozzles, dispensers, fuelTanks, fuelCategories, transactionManager,
                    auditLogger);
            JdbcShiftRepository shifts = new JdbcShiftRepository(jdbcTemplate);
            JdbcSaleRepository sales = new JdbcSaleRepository(jdbcTemplate, clock);
            this.meterReadingService = new DefaultMeterReadingService(new JdbcMeterReadingRepository(jdbcTemplate, clock),
                    shifts, nozzles, dispensers, fuelTanks, sales, transactionManager, auditLogger, clock);
            this.nozzleMaintenanceService = new DefaultNozzleMaintenanceService(
                    new JdbcNozzleMaintenanceRepository(jdbcTemplate, clock), nozzles, dispensers, transactionManager,
                    auditLogger, clock);
            JdbcSupplierRepository suppliers = new JdbcSupplierRepository(jdbcTemplate, clock);
            this.supplierService = new DefaultSupplierService(suppliers, transactionManager, auditLogger);
            JdbcPurchaseOrderRepository purchaseOrders = new JdbcPurchaseOrderRepository(jdbcTemplate, clock);
            this.purchaseOrderService = new DefaultPurchaseOrderService(
                    purchaseOrders, suppliers, fuelCategories, transactionManager, auditLogger, clock);
            this.fuelPurchaseService = new DefaultFuelPurchaseService(
                    new JdbcFuelPurchaseRepository(jdbcTemplate, clock), suppliers, purchaseOrders, fuelCategories,
                    fuelTanks, stockLedger, transactionManager, auditLogger, clock);
            PaymentStrategies paymentStrategies = PaymentStrategies.defaults();
            this.saleService = new DefaultSaleService(
                    sales, new JdbcCustomerRepository(jdbcTemplate, clock), nozzles, dispensers, fuelTanks,
                    fuelCategories, shifts, stockLedger, userRepository, paymentStrategies,
                    new SaleReceiptFormatter(paymentStrategies), transactionManager, auditLogger, clock,
                    applicationInfo.name());
            this.adminBootstrap = new AdminBootstrap(BootstrapAdminConfig.from(properties), userRepository, passwordHasher,
                    passwordPolicy, transactionManager, auditLogger);

            // 4. Background tasks: created here, started by the application after the HTTP server.
            this.scheduledTasks = manage(new ScheduledTasks(List.of(new ScheduledTasks.Task("token-cleanup",
                    new TokenCleanupJob(refreshTokens, resetTokens, clock), tokenCleanupInterval(properties)))));
            this.healthService = new DefaultHealthService(applicationInfo, clock, healthIndicators(database));

            // 4. Web layer.
            this.controllers = List.of(
                    new HealthController(healthService),
                    new AuthController(registrationService, RegisterRequestValidator.create(passwordPolicy), loginService,
                            userProfileService, new RefreshCookies(refreshTokenConfig)),
                    new SessionController(sessionService, new RefreshCookies(refreshTokenConfig)),
                    new PasswordController(passwordService, new RefreshCookies(refreshTokenConfig)),
                    new UserAdminController(userAdminService),
                    new FuelCategoryController(fuelCategoryService),
                    new FuelTankController(fuelTankService),
                    new TankCalibrationController(tankCalibrationService),
                    new StockMovementController(stockMovementService),
                    new DispenserController(dispenserService, new DispenserValidators(clock)),
                    new NozzleController(nozzleService),
                    new MeterReadingController(meterReadingService),
                    new NozzleMaintenanceController(nozzleMaintenanceService, new NozzleMaintenanceValidators(clock)),
                    new SupplierController(supplierService),
                    new PurchaseOrderController(purchaseOrderService, new PurchaseOrderValidators(clock)),
                    new FuelPurchaseController(fuelPurchaseService, new FuelPurchaseValidators(clock)),
                    new SaleController(saleService, new SaleValidators(clock)));
            this.router = buildRouter(controllers);
            this.pipeline = buildPipeline(router, corsConfig, jwtService, jsonCodec, clock);
            this.httpServer = new HttpServerApplication(serverConfig, pipeline);
        } catch (RuntimeException e) {
            // A half-built context must not leak what it already opened.
            closeManagedResources(e);
            throw e;
        }
        log.debug("Application context ready: {} controllers, {} routes", controllers.size(), router.routes().size());
    }

    private static Duration tokenCleanupInterval(ApplicationProperties properties) {
        int minutes = properties.getInt("maintenance.token-cleanup-interval-minutes", 60);
        if (minutes < 1 || minutes > 1440) {
            throw new ConfigurationException("maintenance.token-cleanup-interval-minutes must be between 1 and 1440");
        }
        return Duration.ofMinutes(minutes);
    }

    private static List<HealthIndicator> healthIndicators(Database database) {
        return List.of(
                new DatabaseHealthIndicator(database.dataSource()),
                new DiskSpaceHealthIndicator(Path.of("."), DiskSpaceHealthIndicator.DEFAULT_THRESHOLD_BYTES));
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
    private static HttpPipeline buildPipeline(Router router, CorsConfig corsConfig, JwtService jwtService,
                                              JsonCodec jsonCodec, Clock clock) {
        return HttpPipeline.builder(router)
                .globalMiddleware(new RequestContextMiddleware())
                .globalMiddleware(new SecurityHeadersMiddleware())
                .globalMiddleware(new CorsMiddleware(corsConfig))
                // After routing: every route not registered as public requires a valid access token.
                .routeMiddleware(new AuthenticationMiddleware(jwtService))
                // Then: routes that require a permission are refused (403) without it.
                .routeMiddleware(new AuthorizationMiddleware())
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

    public DatabaseConfig databaseConfig() {
        return databaseConfig;
    }

    public Database database() {
        return database;
    }

    public SecurityConfig securityConfig() {
        return securityConfig;
    }

    public PasswordHasher passwordHasher() {
        return passwordHasher;
    }

    public PasswordPolicy passwordPolicy() {
        return passwordPolicy;
    }

    public UserRepository userRepository() {
        return userRepository;
    }

    public AuditLogger auditLogger() {
        return auditLogger;
    }

    public RegistrationService registrationService() {
        return registrationService;
    }

    public JwtService jwtService() {
        return jwtService;
    }

    public FuelCategoryService fuelCategoryService() {
        return fuelCategoryService;
    }

    public FuelTankService fuelTankService() {
        return fuelTankService;
    }

    public TankCalibrationService tankCalibrationService() {
        return tankCalibrationService;
    }

    public StockMovementService stockMovementService() {
        return stockMovementService;
    }

    public DispenserService dispenserService() {
        return dispenserService;
    }

    public NozzleService nozzleService() {
        return nozzleService;
    }

    public MeterReadingService meterReadingService() {
        return meterReadingService;
    }

    public NozzleMaintenanceService nozzleMaintenanceService() {
        return nozzleMaintenanceService;
    }

    public SupplierService supplierService() {
        return supplierService;
    }

    public PurchaseOrderService purchaseOrderService() {
        return purchaseOrderService;
    }

    public FuelPurchaseService fuelPurchaseService() {
        return fuelPurchaseService;
    }

    public SaleService saleService() {
        return saleService;
    }

    public AdminBootstrap adminBootstrap() {
        return adminBootstrap;
    }

    public UserAdminService userAdminService() {
        return userAdminService;
    }

    public ScheduledTasks scheduledTasks() {
        return scheduledTasks;
    }

    public PasswordService passwordService() {
        return passwordService;
    }

    public SessionService sessionService() {
        return sessionService;
    }

    public LoginService loginService() {
        return loginService;
    }

    public UserProfileService userProfileService() {
        return userProfileService;
    }

    public TransactionManager transactionManager() {
        return transactionManager;
    }

    public JdbcTemplate jdbcTemplate() {
        return jdbcTemplate;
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
