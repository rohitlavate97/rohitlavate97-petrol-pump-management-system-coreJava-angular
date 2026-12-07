package com.petrolpump.controller.sale;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.reading.MeterReadingController;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.User;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.middleware.AuthenticationMiddleware;
import com.petrolpump.middleware.AuthorizationMiddleware;
import com.petrolpump.middleware.RequestContextMiddleware;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.reading.InMemoryMeterReadingRepository;
import com.petrolpump.repository.reading.InMemoryShiftRepository;
import com.petrolpump.repository.sale.InMemoryCustomerRepository;
import com.petrolpump.repository.sale.InMemorySaleRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.reading.DefaultMeterReadingService;
import com.petrolpump.service.sale.DefaultSaleService;
import com.petrolpump.service.sale.payment.PaymentStrategies;
import com.petrolpump.service.sale.receipt.SaleReceiptFormatter;
import com.petrolpump.validation.sale.SaleValidators;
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
import java.time.Instant;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** End-to-end HTTP test covering sales recording, split payments, idempotency, receipts, summary and cancellation. */
class SaleHttpTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final Instant MORNING = Instant.parse("2026-12-08T04:30:00Z");

    private HttpServerApplication app;
    private JwtService jwt;
    private InMemoryFuelTankRepository tanks;
    private long attendant1Id;
    private long attendant2Id;
    private long managerId;

    @BeforeEach
    void setUp() throws Exception {
        Clock clock = Clock.fixed(MORNING, ZoneId.of("Asia/Kolkata"));
        jwt = new JwtService(new SecurityConfig(4, SECRET, "ppms", "ppms-api", Duration.ofMinutes(15), 5,
                Duration.ofMinutes(15)), clock);

        InMemoryUserRepository users = new InMemoryUserRepository(clock);
        User emp1 = new User("ravi", "ravi@example.in", "$2a$04$hash", "Ravi Kumar");
        emp1.grant(RoleCode.EMPLOYEE);
        attendant1Id = users.save(emp1).id();

        User emp2 = new User("kiran", "kiran@example.in", "$2a$04$hash", "Kiran Rao");
        emp2.grant(RoleCode.EMPLOYEE);
        attendant2Id = users.save(emp2).id();

        User mgr = new User("asha", "asha@example.in", "$2a$04$hash", "Asha");
        mgr.grant(RoleCode.MANAGER);
        managerId = users.save(mgr).id();

        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock);
        long petrolId = categories.save(new FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50"))).id();

        tanks = new InMemoryFuelTankRepository(clock);
        FuelTank t1 = new FuelTank("T1", petrolId, new BigDecimal("20000"), new BigDecimal("2000"));
        t1.applyMovement(new BigDecimal("1000.000"));
        long tankId = tanks.save(t1).id();

        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock);
        long d1 = dispensers.save(new Dispenser("D1", "Front", null, null, null)).id();
        InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(clock);
        nozzles.save(new FuelNozzle(d1, 1, tankId, new BigDecimal("1000")));

        InMemoryShiftRepository shifts = new InMemoryShiftRepository();
        InMemoryCustomerRepository customers = new InMemoryCustomerRepository(clock);
        InMemorySaleRepository sales = new InMemorySaleRepository(clock).withCustomers(customers);
        InMemoryMeterReadingRepository readings = new InMemoryMeterReadingRepository(clock).withSales(sales);
        InMemoryStockLedgerRepository ledger = new InMemoryStockLedgerRepository();
        RecordingAuditLogger audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();

        PaymentStrategies strategies = PaymentStrategies.defaults();
        Router.Builder routes = Router.builder();
        new MeterReadingController(new DefaultMeterReadingService(
                readings, shifts, nozzles, dispensers, tanks, sales, tx, audit, clock)).registerRoutes(routes);
        new SaleController(
                new DefaultSaleService(sales, customers, nozzles, dispensers, tanks, categories, shifts, ledger,
                        users, strategies, new SaleReceiptFormatter(strategies), tx, audit, clock, "Apex Fuel Station"),
                new SaleValidators(clock)).registerRoutes(routes);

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

    private HttpResponse<String> send(String method, String path, String json, long userId, RoleCode role,
                                      String idempotencyKey) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + jwt.issue(new AuthenticatedUser(userId, role.name(), Set.of(role))).value())
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) {
            builder.header("Content-Type", "application/json");
        }
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("executes full POS sale lifecycle over HTTP with idempotency, receipt, scoping, cancellation and reconciliation")
    void saleLifecycleOverHttp() throws Exception {
        assertEquals(403, send("POST", "/api/v1/sales", "{}", 99L, RoleCode.CUSTOMER, null).statusCode());

        // Open morning reading and sell 10.000 L via split payment with Idempotency-Key
        assertEquals(201, send("POST", "/api/v1/nozzles/1/meter-readings",
                "{\"shiftId\":1,\"readingDate\":\"2026-12-08\",\"openingReading\":1000}", attendant1Id, RoleCode.EMPLOYEE, null)
                .statusCode());

        String saleBody = "{\"customer\":{\"name\":\"Rohan\",\"phone\":\"9876543210\",\"vehicleNumber\":\"MH12AB1234\"},"
                + "\"items\":[{\"nozzleId\":1,\"quantityLitres\":10}],"
                + "\"payments\":[{\"method\":\"CASH\",\"amount\":500},{\"method\":\"UPI\",\"amount\":555,\"referenceNumber\":\"UTR-8888\"}]}";

        HttpResponse<String> created = send("POST", "/api/v1/sales", saleBody, attendant1Id, RoleCode.EMPLOYEE, "pos-1");
        assertEquals(201, created.statusCode(), created.body());
        String location = created.headers().firstValue("Location").orElseThrow();
        assertTrue(created.body().contains("\"totalAmount\":1055.00"), created.body());
        assertEquals(new BigDecimal("990.000"), tanks.findById(1L).orElseThrow().currentStockLitres());

        // Replay returns 200 OK without deducting tank stock twice
        HttpResponse<String> replay = send("POST", "/api/v1/sales", saleBody, attendant1Id, RoleCode.EMPLOYEE, "pos-1");
        assertEquals(200, replay.statusCode(), replay.body());
        assertEquals(new BigDecimal("990.000"), tanks.findById(1L).orElseThrow().currentStockLitres());

        // Close shift at 1015.000 (dispensed 15 L vs recorded 10 L = 5 L discrepancy)
        assertEquals(200, send("POST", "/api/v1/meter-readings/1/close", "{\"closingReading\":1015}", attendant1Id,
                RoleCode.EMPLOYEE, null).statusCode());
        HttpResponse<String> discrepancies = send("GET", "/api/v1/meter-readings/discrepancies", null, managerId,
                RoleCode.MANAGER, null);
        assertEquals(200, discrepancies.statusCode());
        assertTrue(discrepancies.body().contains("\"recordedSalesLitres\":10.000"), discrepancies.body());
        assertTrue(discrepancies.body().contains("\"salesVarianceLitres\":5.000"), discrepancies.body());

        // Receipt & permission scoping: attendant 1 sees receipt, attendant 2 gets 403, attendant cannot cancel/summarize
        HttpResponse<String> receipt = send("GET", location + "/receipt", null, attendant1Id, RoleCode.EMPLOYEE, null);
        assertEquals(200, receipt.statusCode());
        assertTrue(receipt.body().contains("Apex Fuel Station"), receipt.body());
        assertTrue(receipt.body().contains("Ravi Kumar"), receipt.body());

        assertEquals(403, send("GET", location, null, attendant2Id, RoleCode.EMPLOYEE, null).statusCode());
        assertEquals(403, send("GET", "/api/v1/sales/daily-summary", null, attendant1Id, RoleCode.EMPLOYEE, null).statusCode());
        assertEquals(403, send("POST", location + "/cancel", "{\"reason\":\"Attendant attempt\"}",
                attendant1Id, RoleCode.EMPLOYEE, null).statusCode());

        // Manager checks daily summary, then cancels sale returning stock to 1000.000 L
        HttpResponse<String> summary = send("GET", "/api/v1/sales/daily-summary?date=2026-12-08", null,
                managerId, RoleCode.MANAGER, null);
        assertEquals(200, summary.statusCode());
        assertTrue(summary.body().contains("\"completedCount\":1"), summary.body());

        HttpResponse<String> cancelled = send("POST", location + "/cancel", "{\"reason\":\"Billed wrong nozzle\"}",
                managerId, RoleCode.MANAGER, null);
        assertEquals(200, cancelled.statusCode(), cancelled.body());
        assertTrue(cancelled.body().contains("\"status\":\"CANCELLED\""), cancelled.body());
        assertEquals(new BigDecimal("1000.000"), tanks.findById(1L).orElseThrow().currentStockLitres());
    }
}
