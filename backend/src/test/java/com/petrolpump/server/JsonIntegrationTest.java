package com.petrolpump.server;

import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** JSON in, JSON out, through the real server. */
class JsonIntegrationTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    record CreateFuelPurchase(String invoiceNumber, BigDecimal quantityLitres, BigDecimal unitPrice, LocalDate invoiceDate) {
    }

    record FuelPurchaseCreated(long id, String invoiceNumber, BigDecimal quantityLitres, BigDecimal unitPrice,
                               BigDecimal totalAmount, LocalDate invoiceDate) {
    }

    private HttpServerApplication app;

    @BeforeEach
    void setUp() {
        Router router = Router.builder()
                .post("/api/v1/fuel-purchases", request -> {
                    CreateFuelPurchase in = request.bodyAs(CreateFuelPurchase.class);
                    BigDecimal total = in.quantityLitres().multiply(in.unitPrice());
                    return ServerResponse.created("Fuel purchase recorded", new FuelPurchaseCreated(
                            1, in.invoiceNumber(), in.quantityLitres(), in.unitPrice(), total, in.invoiceDate()),
                            "/api/v1/fuel-purchases/1");
                })
                .build();
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 2, 10, 0, 1),
                HttpPipeline.builder(router).build());
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpResponse<String> post(String contentType, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + "/api/v1/fuel-purchases"))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("decimals keep their exact scale through request, calculation and response")
    void exactMoneyRoundTrip() throws Exception {
        HttpResponse<String> response = post("application/json",
                "{\"invoiceNumber\":\"INV-7\",\"quantityLitres\":12000.500,\"unitPrice\":92.35,\"invoiceDate\":\"2026-11-16\"}");

        assertEquals(201, response.statusCode());
        assertTrue(response.body().contains("\"quantityLitres\":12000.500"), response.body());
        assertTrue(response.body().contains("\"unitPrice\":92.35"), response.body());
        // BigDecimal multiplication is exact and keeps scale 3 + 2 = 5: 12000.500 x 92.35 = 1108246.17500.
        // (double cannot represent most decimal fractions exactly: 0.1 + 0.2 == 0.30000000000000004)
        assertTrue(response.body().contains("\"totalAmount\":1108246.17500"), response.body());
        assertTrue(response.body().contains("\"invoiceDate\":\"2026-11-16\""), response.body());
    }

    @Test
    @DisplayName("wrong content type is 415")
    void unsupportedMediaType() throws Exception {
        HttpResponse<String> response = post("text/plain", "{}");

        assertEquals(415, response.statusCode());
        assertTrue(response.body().contains("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    @DisplayName("malformed JSON, unknown fields and wrong types are 400 with safe messages")
    void badRequests() throws Exception {
        HttpResponse<String> malformed = post("application/json", "{\"invoiceNumber\": ");
        HttpResponse<String> unknown = post("application/json", "{\"invoiceNo\":\"INV-7\"}");
        HttpResponse<String> wrongType = post("application/json", "{\"quantityLitres\":\"lots\"}");

        assertEquals(400, malformed.statusCode());
        assertTrue(malformed.body().contains("\"message\":\"Malformed JSON\""), malformed.body());
        assertEquals(400, unknown.statusCode());
        assertTrue(unknown.body().contains("\"message\":\"Unknown field 'invoiceNo'\""), unknown.body());
        assertEquals(400, wrongType.statusCode());
        assertTrue(wrongType.body().contains("\"message\":\"Invalid value for field 'quantityLitres'\""), wrongType.body());
    }

    @Test
    @DisplayName("empty body is 400")
    void emptyBody() throws Exception {
        HttpResponse<String> response = post("application/json", "");

        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("Request body is required"));
    }
}
