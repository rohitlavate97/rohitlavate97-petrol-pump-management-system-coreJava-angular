package com.petrolpump.controller.purchasing;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.purchasing.PurchaseOrderController;
import com.petrolpump.controller.purchasing.SupplierController;
import com.petrolpump.controller.tank.FuelTankController;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.InMemoryFuelPurchaseRepository;
import com.petrolpump.repository.purchasing.InMemoryPurchaseOrderRepository;
import com.petrolpump.repository.purchasing.InMemorySupplierRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.purchasing.DefaultFuelPurchaseService;
import com.petrolpump.service.purchasing.DefaultPurchaseOrderService;
import com.petrolpump.service.purchasing.DefaultSupplierService;
import com.petrolpump.service.tank.DefaultFuelTankService;
import com.petrolpump.validation.purchasing.FuelPurchaseValidators;
import com.petrolpump.validation.purchasing.PurchaseOrderValidators;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** End-to-end HTTP test for receiving fuel purchases, updating tank stock & POs, and role-gated payments. */
class FuelPurchaseHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private HttpServerApplication app;
    private JwtService jwt;

    @BeforeEach
    void setUp() throws Exception {
        Clock clock = Clock.system(ZoneId.of("Asia/Kolkata"));
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);

        InMemoryPurchaseOrderRepository orders = new InMemoryPurchaseOrderRepository(clock);
        InMemorySupplierRepository suppliers = new InMemorySupplierRepository(clock).inUseWhen(orders::hasOpenOrderForSupplier);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50")));
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(clock);
        InMemoryStockLedgerRepository ledger = new InMemoryStockLedgerRepository();
        InMemoryFuelPurchaseRepository purchases = new InMemoryFuelPurchaseRepository(clock);

        RecordingAuditLogger audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();
        Router.Builder routes = Router.builder();
        new FuelTankController(new DefaultFuelTankService(tanks, ledger, categories, tx, audit, clock)).registerRoutes(routes);
        new SupplierController(new DefaultSupplierService(suppliers, tx, audit)).registerRoutes(routes);
        new PurchaseOrderController(new DefaultPurchaseOrderService(orders, suppliers, categories, tx, audit, clock),
                new PurchaseOrderValidators(clock)).registerRoutes(routes);
        new FuelPurchaseController(
                new DefaultFuelPurchaseService(purchases, suppliers, orders, categories, tanks, ledger, tx, audit, clock),
                new FuelPurchaseValidators(clock)).registerRoutes(routes);

        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1),
                HttpPipeline.builder(routes.build())
                        .globalMiddleware(new RequestContextMiddleware())
                        .routeMiddleware(new AuthenticationMiddleware(jwt))
                        .routeMiddleware(new AuthorizationMiddleware())
                        .build());
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpResponse<String> send(String method, String path, String json, RoleCode role) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + jwt.issue(new AuthenticatedUser(1, "user", Set.of(role))).value())
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("receives PO deliveries into tanks over HTTP, updates PO/tank state, and gates payment management to ADMIN+")
    void purchaseLifecycleOverHttp() throws Exception {
        assertEquals(403, send("GET", "/api/v1/fuel-purchases", null, RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("POST", "/api/v1/fuel-purchases", "{}", RoleCode.EMPLOYEE).statusCode());

        assertEquals(201, send("POST", "/api/v1/fuel-tanks",
                "{\"tankNumber\":\"T1\",\"fuelCategoryId\":1,\"capacityLitres\":20000,\"minThresholdLitres\":2000,\"openingStockLitres\":5000}",
                RoleCode.ADMIN).statusCode());
        assertEquals(201, send("POST", "/api/v1/suppliers",
                "{\"code\":\"IOCL\",\"name\":\"Indian Oil Corp\"}", RoleCode.MANAGER).statusCode());
        assertEquals(201, send("POST", "/api/v1/purchase-orders",
                "{\"supplierId\":1,\"submit\":true,\"items\":[{\"fuelCategoryId\":1,\"quantityLitres\":6000,\"unitPrice\":95.00,\"taxRate\":18}]}",
                RoleCode.MANAGER).statusCode());

        // MANAGER receives partial delivery (4000 L) against PO #1
        HttpResponse<String> received = send("POST", "/api/v1/fuel-purchases",
                "{\"supplierId\":1,\"purchaseOrderId\":1,\"tankId\":1,\"invoiceNumber\":\"IOCL/001\","
                        + "\"quantityLitres\":4000,\"unitPrice\":95.00,\"taxRate\":18.00}",
                RoleCode.MANAGER);
        assertEquals(201, received.statusCode(), received.body());
        String location = received.headers().firstValue("Location").orElseThrow();
        assertTrue(received.body().contains("\"totalAmount\":448400.00"), received.body());
        assertTrue(received.body().contains("\"tankStockAfterLitres\":9000.000"), received.body());

        // PO is now PARTIALLY_RECEIVED and tank stock is 9000.000
        assertTrue(send("GET", "/api/v1/purchase-orders/1", null, RoleCode.MANAGER).body()
                .contains("\"status\":\"PARTIALLY_RECEIVED\""));
        assertTrue(send("GET", "/api/v1/fuel-tanks/1", null, RoleCode.MANAGER).body()
                .contains("\"currentStockLitres\":9000.000"));

        // MANAGER lacks PURCHASE_PAYMENT_MANAGE (403); ADMIN updates payment to PARTIALLY_PAID then PAID
        assertEquals(403, send("PATCH", location + "/payment-status",
                "{\"paymentStatus\":\"PAID\"}", RoleCode.MANAGER).statusCode());

        HttpResponse<String> partialPay = send("PATCH", location + "/payment-status",
                "{\"paymentStatus\":\"PARTIALLY_PAID\",\"paidAmount\":200000.00,\"paymentReference\":\"NEFT-1\"}",
                RoleCode.ADMIN);
        assertEquals(200, partialPay.statusCode(), partialPay.body());
        assertTrue(partialPay.body().contains("\"paymentStatus\":\"PARTIALLY_PAID\""), partialPay.body());

        HttpResponse<String> settled = send("PATCH", location + "/payment-status",
                "{\"paymentStatus\":\"PAID\",\"paymentReference\":\"NEFT-2\"}", RoleCode.ADMIN);
        assertEquals(200, settled.statusCode(), settled.body());
        assertTrue(settled.body().contains("\"paymentStatus\":\"PAID\""), settled.body());
        assertTrue(settled.body().contains("\"paidAmount\":448400.00"), settled.body());

        // Receive remaining 2000 L to complete PO -> RECEIVED
        assertEquals(201, send("POST", "/api/v1/fuel-purchases",
                "{\"supplierId\":1,\"purchaseOrderId\":1,\"tankId\":1,\"invoiceNumber\":\"IOCL/002\","
                        + "\"quantityLitres\":2000,\"unitPrice\":95.00,\"taxRate\":18.00}",
                RoleCode.MANAGER).statusCode());
        assertTrue(send("GET", "/api/v1/purchase-orders/1", null, RoleCode.MANAGER).body()
                .contains("\"status\":\"RECEIVED\""));
    }
}
