package com.petrolpump.controller.purchasing;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.purchasing.InMemoryPurchaseOrderRepository;
import com.petrolpump.repository.purchasing.InMemorySupplierRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.purchasing.DefaultPurchaseOrderService;
import com.petrolpump.service.purchasing.DefaultSupplierService;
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

/** End-to-end supplier and purchase-order HTTP flow with authentication and authorization. */
class PurchasingHttpTest {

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

        RecordingAuditLogger audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();
        Router.Builder routes = Router.builder();
        new SupplierController(new DefaultSupplierService(suppliers, tx, audit)).registerRoutes(routes);
        new PurchaseOrderController(new DefaultPurchaseOrderService(orders, suppliers, categories, tx, audit, clock),
                new PurchaseOrderValidators(clock)).registerRoutes(routes);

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
    @DisplayName("registers a supplier, creates/updates/submits a PO, and enforces role permissions")
    void lifecycleOverHttp() throws Exception {
        assertEquals(403, send("GET", "/api/v1/suppliers", null, RoleCode.EMPLOYEE).statusCode());
        assertEquals(403, send("GET", "/api/v1/purchase-orders", null, RoleCode.EMPLOYEE).statusCode());

        HttpResponse<String> supplier = send("POST", "/api/v1/suppliers",
                "{\"code\":\"IOCL\",\"name\":\"Indian Oil Corp\",\"gstin\":\"27AAPFU0939F1ZV\",\"phone\":\"9876543210\"}",
                RoleCode.MANAGER);
        assertEquals(201, supplier.statusCode(), supplier.body());

        HttpResponse<String> createdPo = send("POST", "/api/v1/purchase-orders",
                "{\"supplierId\":1,\"items\":[{\"fuelCategoryId\":1,\"quantityLitres\":5000,\"unitPrice\":95.00,\"taxRate\":18}]}",
                RoleCode.MANAGER);
        assertEquals(201, createdPo.statusCode(), createdPo.body());
        String poLocation = createdPo.headers().firstValue("Location").orElseThrow();
        assertTrue(createdPo.body().contains("\"totalAmount\":560500.00"), createdPo.body());
        assertTrue(createdPo.body().contains("\"status\":\"DRAFT\""), createdPo.body());

        HttpResponse<String> updatedPo = send("PUT", poLocation,
                "{\"supplierId\":1,\"notes\":\"Updated qty\",\"items\":[{\"fuelCategoryId\":1,\"quantityLitres\":6000,\"unitPrice\":95.00}]}",
                RoleCode.ADMIN);
        assertEquals(200, updatedPo.statusCode(), updatedPo.body());
        assertTrue(updatedPo.body().contains("\"totalAmount\":570000.00"), updatedPo.body());

        HttpResponse<String> submitted = send("PATCH", poLocation + "/status", "{\"status\":\"SUBMITTED\"}", RoleCode.MANAGER);
        assertEquals(200, submitted.statusCode(), submitted.body());
        assertTrue(submitted.body().contains("\"status\":\"SUBMITTED\""), submitted.body());

        // Supplier with open PO cannot be deleted
        HttpResponse<String> blockedDelete = send("DELETE", "/api/v1/suppliers/1", null, RoleCode.MANAGER);
        assertEquals(409, blockedDelete.statusCode());
        assertTrue(blockedDelete.body().contains("\"code\":\"RESOURCE_IN_USE\""), blockedDelete.body());

        // Cancel PO, then delete supplier
        assertEquals(200, send("PATCH", poLocation + "/status",
                "{\"status\":\"CANCELLED\",\"reason\":\"Cancelled by station\"}", RoleCode.MANAGER).statusCode());
        assertEquals(204, send("DELETE", "/api/v1/suppliers/1", null, RoleCode.MANAGER).statusCode());
        assertTrue(send("GET", poLocation, null, RoleCode.MANAGER).body().contains("\"supplierCode\":\"IOCL\""));
    }
}
