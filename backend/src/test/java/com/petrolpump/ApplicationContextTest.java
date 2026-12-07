package com.petrolpump;

import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.controller.health.HealthController;
import com.petrolpump.database.DatabaseFactory;
import com.petrolpump.enums.Permission;
import com.petrolpump.repository.user.JdbcUserRepository;
import com.petrolpump.scheduling.ScheduledTasks;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.exception.ConfigurationException;
import com.petrolpump.exception.DatabaseStartupException;
import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.RequestPath;
import com.petrolpump.server.Route;
import com.petrolpump.server.RouteMatch;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationContextTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T04:30:00Z"), ZoneOffset.UTC);

    private static ApplicationContext context() {
        return context(TestDatabases.healthy());
    }

    private static ApplicationContext context(DatabaseFactory databaseFactory) {
        return new ApplicationContext(ApplicationProperties.of(PetrolPumpApplicationTest.testProperties(0)), CLOCK,
                databaseFactory);
    }

    @Test
    @DisplayName("wires configuration, services, controllers, router and pipeline")
    void wiring() {
        ApplicationContext context = context();

        assertEquals("PPMS", context.applicationInfo().name());
        assertTrue(context.controllers().stream().anyMatch(HealthController.class::isInstance));
        assertInstanceOf(RouteMatch.Found.class,
                context.router().resolve(HttpMethod.GET, RequestPath.segments(HealthController.PATH)));
        assertSame(context.router(), context.pipeline().router());
        assertSame(context.jsonCodec(), context.pipeline().jsonCodec());
        assertSame(CLOCK, context.pipeline().clock());
        assertEquals(List.of("database", "diskSpace"),
                context.healthService().health().components().stream().map(c -> c.name()).toList());
        assertEquals("jdbc:postgresql://localhost:5432/ppms_test", context.databaseConfig().url());
        assertSame(context.jdbcTemplate(), context.jdbcTemplate());
        assertFalse(context.transactionManager().isActive());
        assertEquals(4, context.securityConfig().bcryptCost());
        assertTrue(context.passwordHasher().hash("tanker arrives every tuesday").startsWith("$2a$04$"));
        assertTrue(context.passwordPolicy().check("tanker arrives every tuesday", "asha", null).isEmpty());
        assertInstanceOf(JdbcUserRepository.class, context.userRepository());
        assertInstanceOf(RouteMatch.Found.class,
                context.router().resolve(HttpMethod.POST, RequestPath.segments("/api/v1/auth/register")));
        assertInstanceOf(RouteMatch.Found.class,
                context.router().resolve(HttpMethod.POST, RequestPath.segments("/api/v1/auth/login")));
        assertTrue(routeOf(context, HttpMethod.GET, "/api/v1/health").isPublic());
        assertTrue(routeOf(context, HttpMethod.POST, "/api/v1/auth/login").isPublic());
        assertFalse(routeOf(context, HttpMethod.GET, "/api/v1/auth/me").isPublic(), "authenticated by default");
        assertFalse(routeOf(context, HttpMethod.POST, "/api/v1/auth/password/change").isPublic());
        assertTrue(routeOf(context, HttpMethod.POST, "/api/v1/auth/password/forgot").isPublic());
        assertTrue(routeOf(context, HttpMethod.POST, "/api/v1/auth/password/reset").isPublic());
        assertInstanceOf(ScheduledTasks.class, context.scheduledTasks());
        assertEquals(Permission.USER_READ, routeOf(context, HttpMethod.GET, "/api/v1/users").permission());
        assertEquals(Permission.USER_MANAGE, routeOf(context, HttpMethod.PUT, "/api/v1/users/1/roles").permission());
        assertEquals(Permission.FUEL_MANAGE, routeOf(context, HttpMethod.PATCH, "/api/v1/fuel-categories/1/price").permission());
        assertEquals(Permission.TANK_READ, routeOf(context, HttpMethod.GET, "/api/v1/fuel-tanks").permission());
        assertEquals(Permission.TANK_CALIBRATE, routeOf(context, HttpMethod.PUT, "/api/v1/fuel-tanks/1/calibration").permission());
        assertEquals(Permission.TANK_READ, routeOf(context, HttpMethod.GET, "/api/v1/fuel-tanks/1/stock-movements").permission());
        assertEquals(Permission.STOCK_ADJUST, routeOf(context, HttpMethod.POST, "/api/v1/fuel-tanks/1/stock-adjustments").permission());
        assertEquals(Permission.DISPENSER_READ, routeOf(context, HttpMethod.GET, "/api/v1/dispensers").permission());
        assertEquals(Permission.DISPENSER_STATUS, routeOf(context, HttpMethod.PATCH, "/api/v1/dispensers/1/status").permission());
        assertEquals(Permission.DISPENSER_MANAGE, routeOf(context, HttpMethod.POST, "/api/v1/dispensers/1/nozzles").permission());
        assertEquals(Permission.DISPENSER_STATUS, routeOf(context, HttpMethod.PATCH, "/api/v1/nozzles/1/status").permission());
        assertEquals(Permission.METER_READING_RECORD, routeOf(context, HttpMethod.POST, "/api/v1/nozzles/1/meter-readings").permission());
        assertEquals(Permission.METER_READING_REVIEW, routeOf(context, HttpMethod.GET, "/api/v1/meter-readings/discrepancies").permission());
        assertEquals(Permission.DISPENSER_STATUS, routeOf(context, HttpMethod.POST, "/api/v1/nozzles/1/maintenance").permission());
        assertEquals(Permission.DISPENSER_READ, routeOf(context, HttpMethod.GET, "/api/v1/nozzle-maintenance/summary").permission());
        assertEquals("/api/v1/nozzle-maintenance/summary", routeOf(context, HttpMethod.GET, "/api/v1/nozzle-maintenance/summary").template().toString());
        assertEquals(Permission.DISPENSER_STATUS, routeOf(context, HttpMethod.POST, "/api/v1/nozzle-maintenance/1/complete").permission());
        assertEquals(Permission.SUPPLIER_READ, routeOf(context, HttpMethod.GET, "/api/v1/suppliers").permission());
        assertEquals(Permission.SUPPLIER_MANAGE, routeOf(context, HttpMethod.POST, "/api/v1/suppliers").permission());
        assertEquals(Permission.PURCHASE_READ, routeOf(context, HttpMethod.GET, "/api/v1/purchase-orders").permission());
        assertEquals(Permission.PURCHASE_ORDER_MANAGE, routeOf(context, HttpMethod.POST, "/api/v1/purchase-orders").permission());
        assertEquals(Permission.PURCHASE_READ, routeOf(context, HttpMethod.GET, "/api/v1/fuel-purchases").permission());
        assertEquals(Permission.PURCHASE_RECEIVE, routeOf(context, HttpMethod.POST, "/api/v1/fuel-purchases").permission());
        assertEquals(Permission.PURCHASE_PAYMENT_MANAGE,
                routeOf(context, HttpMethod.PATCH, "/api/v1/fuel-purchases/1/payment-status").permission());
        assertEquals(Permission.SALE_RECORD, routeOf(context, HttpMethod.POST, "/api/v1/sales").permission());
        assertEquals(Permission.SALE_READ, routeOf(context, HttpMethod.GET, "/api/v1/sales").permission());
        assertEquals(Permission.SALE_READ_ALL, routeOf(context, HttpMethod.GET, "/api/v1/sales/daily-summary").permission());
        assertEquals("/api/v1/sales/daily-summary",
                routeOf(context, HttpMethod.GET, "/api/v1/sales/daily-summary").template().toString());
        assertEquals(Permission.SALE_READ, routeOf(context, HttpMethod.GET, "/api/v1/sales/1/receipt").permission());
        assertEquals(Permission.SALE_CANCEL, routeOf(context, HttpMethod.POST, "/api/v1/sales/1/cancel").permission());
        assertEquals("/api/v1/fuel-tanks/low-stock", routeOf(context, HttpMethod.GET, "/api/v1/fuel-tanks/low-stock").template().toString());
    }

    private static Route routeOf(ApplicationContext context, HttpMethod method, String path) {
        return ((RouteMatch.Found) context.router().resolve(method, RequestPath.segments(path))).route();
    }

    @Test
    @DisplayName("components are singletons within a context")
    void singletons() {
        ApplicationContext context = context();

        assertSame(context.healthService(), context.healthService());
        assertSame(context.httpServer(), context.httpServer());
    }

    @Test
    @DisplayName("invalid configuration fails while building the context")
    void invalidConfiguration() {
        assertThrows(ConfigurationException.class,
                () -> new ApplicationContext(ApplicationProperties.of(Map.of("app.name", "PPMS")), CLOCK,
                        TestDatabases.healthy()));
    }

    @Test
    @DisplayName("the database is closed with the context, after resources created later")
    void closesDatabase() {
        TestDatabases.Healthy databases = TestDatabases.healthy();
        ApplicationContext context = context(databases);
        List<String> order = new ArrayList<>();
        context.manage(() -> order.add("later resource, closes first"));

        context.close();

        assertEquals(1, databases.closes());
        assertEquals(List.of("later resource, closes first"), order);
    }

    @Test
    @DisplayName("a database that cannot start aborts context creation")
    void databaseStartupFailure() {
        DatabaseFactory broken = config -> {
            throw new DatabaseStartupException("Cannot connect", new RuntimeException("refused"));
        };

        assertThrows(DatabaseStartupException.class, () -> context(broken));
    }

    @Test
    @DisplayName("managed resources close in reverse order, once")
    void closesInReverseOrder() {
        ApplicationContext context = context();
        List<String> closed = new ArrayList<>();
        context.manage(() -> closed.add("dataSource"));
        context.manage(() -> closed.add("scheduler"));

        context.close();
        context.close();

        assertEquals(List.of("scheduler", "dataSource"), closed);
    }

    @Test
    @DisplayName("a failing close does not stop the others; failures are reported together")
    void closeFailures() {
        ApplicationContext context = context();
        List<String> closed = new ArrayList<>();
        context.manage(() -> closed.add("first"));
        context.manage(() -> {
            throw new IllegalStateException("second failed");
        });
        context.manage(() -> {
            throw new IllegalStateException("third failed");
        });

        IllegalStateException failure = assertThrows(IllegalStateException.class, context::close);

        assertEquals(List.of("first"), closed);
        assertEquals("third failed", failure.getCause().getMessage());
        assertEquals("second failed", failure.getSuppressed()[0].getMessage());
    }

    @Test
    @DisplayName("the token cleanup interval is validated")
    void cleanupInterval() {
        Map<String, String> properties = PetrolPumpApplicationTest.testProperties(0);
        properties.put("maintenance.token-cleanup-interval-minutes", "0");

        assertThrows(ConfigurationException.class,
                () -> new ApplicationContext(ApplicationProperties.of(properties), CLOCK, TestDatabases.healthy()));
    }
}
