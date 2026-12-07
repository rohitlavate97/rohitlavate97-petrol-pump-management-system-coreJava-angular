package com.petrolpump.validation;

import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerResponse;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 400 vs 422 and the fieldErrors envelope, end to end. */
class ValidationIntegrationTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    record SupplierRequest(String name, String gstin, String phone, String portalPassword) {
    }

    record PurchaseItem(Long tankId, BigDecimal quantityLitres, BigDecimal unitPrice) {
    }

    record PurchaseRequest(SupplierRequest supplier, List<PurchaseItem> items) {
    }

    private static final Validator<SupplierRequest> SUPPLIER = Validator.forType(SupplierRequest.class)
            .field("name", SupplierRequest::name, Rules.notBlank(), Rules.length(2, 100))
            .field("gstin", SupplierRequest::gstin, Rules.notBlank(), DomainRules.gstin())
            .field("phone", SupplierRequest::phone, DomainRules.indianMobile())
            .sensitiveField("portalPassword", SupplierRequest::portalPassword, Rules.length(12, 128))
            .build();

    private static final Validator<PurchaseItem> ITEM = Validator.forType(PurchaseItem.class)
            .field("tankId", PurchaseItem::tankId, Rules.notNull(), Rules.min(1L))
            .field("quantityLitres", PurchaseItem::quantityLitres, Rules.notNull(), DomainRules.litres())
            .field("unitPrice", PurchaseItem::unitPrice, Rules.notNull(), DomainRules.pricePerLitre())
            .build();

    private static final Validator<PurchaseRequest> PURCHASE = Validator.forType(PurchaseRequest.class)
            .field("supplier", PurchaseRequest::supplier, Rules.notNull())
            .nested("supplier", PurchaseRequest::supplier, SUPPLIER)
            .field("items", PurchaseRequest::items, Rules.notEmpty())
            .each("items", PurchaseRequest::items, ITEM)
            .build();

    private HttpServerApplication app;

    @BeforeEach
    void setUp() {
        Router router = Router.builder()
                .post("/api/v1/fuel-purchases", request -> {
                    PurchaseRequest purchase = request.bodyAs(PurchaseRequest.class, PURCHASE);
                    return ServerResponse.created("Purchase recorded", purchase.items().size(), "/api/v1/fuel-purchases/1");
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

    private HttpResponse<String> post(String json) throws Exception {
        return CLIENT.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + "/api/v1/fuel-purchases"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("valid nested request is accepted")
    void valid() throws Exception {
        HttpResponse<String> response = post("""
                {"supplier":{"name":"Shree Fuels","gstin":"27AAPFU0939F1ZV","phone":"9876543210"},
                 "items":[{"tankId":1,"quantityLitres":12000.500,"unitPrice":92.35}]}""");

        assertEquals(201, response.statusCode(), response.body());
    }

    @Test
    @DisplayName("invalid values are a 422 listing every problem with its path")
    void allErrorsAtOnce() throws Exception {
        HttpResponse<String> response = post("""
                {"supplier":{"name":"S","gstin":"27AAPFU0939F1ZW","phone":"12345","portalPassword":"hunter2"},
                 "items":[{"tankId":1,"quantityLitres":10,"unitPrice":92.35},
                          {"tankId":0,"quantityLitres":1.2345,"unitPrice":-1}]}""");
        String body = response.body();

        assertEquals(422, response.statusCode(), body);
        assertTrue(body.contains("\"code\":\"VALIDATION_FAILED\""), body);
        for (String field : new String[] {"supplier.name", "supplier.gstin", "supplier.phone", "supplier.portalPassword",
                "items[1].tankId", "items[1].quantityLitres", "items[1].unitPrice"}) {
            assertTrue(body.contains("\"field\":\"" + field + "\""), field + " missing in " + body);
        }
        assertTrue(body.contains("\"message\":\"has an invalid check character\""), body);
        assertFalse(body.contains("hunter2"), "a sensitive value was echoed: " + body);
    }

    @Test
    @DisplayName("structural problems stay 400; semantic problems are 422")
    void badRequestVersusUnprocessable() throws Exception {
        assertEquals(400, post("{\"supplier\": }").statusCode());
        assertEquals(400, post("{\"items\":[{\"tankId\":\"one\"}]}").statusCode());
        assertEquals(422, post("{\"items\":[]}").statusCode());
    }
}
