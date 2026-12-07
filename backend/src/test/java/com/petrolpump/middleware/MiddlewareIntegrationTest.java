package com.petrolpump.middleware;

import com.petrolpump.config.CorsConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.validation.FieldError;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The full pipeline over real HTTP: request id, security headers, CORS and error envelopes together. */
class MiddlewareIntegrationTest {

    private static final String APP_ORIGIN = "http://localhost:4200";
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    private HttpServerApplication app;

    @BeforeEach
    void setUp() {
        Router router = Router.builder()
                .get("/api/v1/ping", request -> ServerResponse.ok("pong", null))
                .post("/api/v1/sales", request -> {
                    throw new BusinessRuleException("INSUFFICIENT_STOCK", "Tank T1 has only 20.000 L of diesel");
                })
                .post("/api/v1/fuel-categories", request -> {
                    throw new ValidationException(List.of(new FieldError("pricePerLitre", "must be greater than 0", -5)));
                })
                .build();
        HttpPipeline pipeline = HttpPipeline.builder(router)
                .globalMiddleware(new RequestContextMiddleware())
                .globalMiddleware(new SecurityHeadersMiddleware())
                .globalMiddleware(new CorsMiddleware(new CorsConfig(Set.of(APP_ORIGIN), CorsConfig.DEFAULT_METHODS,
                        CorsConfig.DEFAULT_ALLOWED_HEADERS, CorsConfig.DEFAULT_EXPOSED_HEADERS, true, 600)))
                .build();
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 20, 0, 1), pipeline);
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path)).timeout(Duration.ofSeconds(5));
    }

    private static HttpResponse<String> send(HttpRequest request) throws Exception {
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String header(HttpResponse<?> response, String name) {
        return response.headers().firstValue(name).orElse(null);
    }

    @Test
    @DisplayName("the client's request id is echoed; one is generated otherwise")
    void requestId() throws Exception {
        HttpResponse<String> echoed = send(request("/api/v1/ping").header("X-Request-Id", "client-123").build());
        HttpResponse<String> generated = send(request("/api/v1/ping").build());

        assertEquals("client-123", header(echoed, "X-Request-Id"));
        assertEquals(36, header(generated, "X-Request-Id").length());
    }

    @Test
    @DisplayName("error responses carry the request id, security headers and the documented envelope")
    void errorResponses() throws Exception {
        HttpResponse<String> notFound = send(request("/api/v1/missing").header("X-Request-Id", "trace-404").build());
        HttpResponse<String> conflict = send(request("/api/v1/sales").POST(HttpRequest.BodyPublishers.ofString("{}")).build());

        assertEquals(404, notFound.statusCode());
        assertTrue(notFound.body().contains("\"requestId\":\"trace-404\""));
        assertEquals("nosniff", header(notFound, "X-Content-Type-Options"));
        assertEquals("no-store", header(notFound, "Cache-Control"));
        assertEquals(409, conflict.statusCode());
        assertTrue(conflict.body().contains("\"code\":\"INSUFFICIENT_STOCK\""));
        assertTrue(conflict.body().contains("Tank T1 has only 20.000 L of diesel"));
    }

    @Test
    @DisplayName("validation failures return 422 with field errors")
    void validation() throws Exception {
        HttpResponse<String> response = send(request("/api/v1/fuel-categories").POST(HttpRequest.BodyPublishers.ofString("{}")).build());

        assertEquals(422, response.statusCode());
        assertTrue(response.body().contains("\"fieldErrors\":[{\"field\":\"pricePerLitre\""));
    }

    @Test
    @DisplayName("CORS preflight from the Angular origin succeeds; from another origin it is rejected")
    void preflight() throws Exception {
        HttpResponse<String> allowed = send(request("/api/v1/sales")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", APP_ORIGIN)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type")
                .build());
        HttpResponse<String> denied = send(request("/api/v1/sales")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "https://evil.example")
                .header("Access-Control-Request-Method", "POST")
                .build());

        assertEquals(204, allowed.statusCode());
        assertEquals(APP_ORIGIN, header(allowed, "Access-Control-Allow-Origin"));
        assertEquals("true", header(allowed, "Access-Control-Allow-Credentials"));
        assertTrue(header(allowed, "X-Request-Id") != null);
        assertEquals(403, denied.statusCode());
        assertTrue(denied.body().contains("CORS_REJECTED"));
        assertTrue(header(denied, "Access-Control-Allow-Origin") == null);
    }

    @Test
    @DisplayName("actual cross-origin request gets CORS headers only for the allowed origin")
    void actualRequest() throws Exception {
        HttpResponse<String> allowed = send(request("/api/v1/ping").header("Origin", APP_ORIGIN).build());
        HttpResponse<String> other = send(request("/api/v1/ping").header("Origin", "https://evil.example").build());

        assertEquals(APP_ORIGIN, header(allowed, "Access-Control-Allow-Origin"));
        assertEquals("X-Request-Id, Location", header(allowed, "Access-Control-Expose-Headers"));
        assertEquals(200, other.statusCode());
        assertFalse(other.headers().firstValue("Access-Control-Allow-Origin").isPresent());
    }
}
