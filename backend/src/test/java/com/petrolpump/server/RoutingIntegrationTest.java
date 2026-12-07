package com.petrolpump.server;

import com.petrolpump.config.ServerConfig;
import com.petrolpump.constants.AppConstants;
import com.petrolpump.enums.ExecutorType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** End-to-end routing over real TCP with the JDK HttpClient. */
class RoutingIntegrationTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    private HttpServerApplication app;

    record Listing(int page, int sorts) {
    }

    record Tank(long id) {
    }

    record Supplier(String code) {
    }

    record Echo(int bytes) {
    }

    @BeforeEach
    void setUp() {
        Router router = Router.builder()
                .get("/api/v1/fuel-tanks", request -> ServerResponse.ok("tanks",
                        new Listing(request.queryParams().intValue("page", 0), request.queryParams().all("sort").size())))
                .get("/api/v1/fuel-tanks/low-stock", request -> ServerResponse.ok("low stock", List.of()))
                .get("/api/v1/fuel-tanks/{id}", request -> ServerResponse.ok("tank", new Tank(request.pathParamAsId("id"))))
                .get("/api/v1/suppliers/{code}", request -> ServerResponse.ok("supplier", new Supplier(request.pathParam("code"))))
                .post("/api/v1/echo", request -> ServerResponse.created("echoed",
                        new Echo(request.bodyBytes().length), "/api/v1/echo/1"))
                .build();
        app = new HttpServerApplication(new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 4, 50, 0, 1), HttpPipeline.builder(router).build());
        app.start();
    }

    @AfterEach
    void tearDown() {
        app.stop();
    }

    private HttpResponse<String> send(String method, String path, HttpRequest.BodyPublisher body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + app.port() + path))
                .timeout(Duration.ofSeconds(5))
                .method(method, body)
                .build();
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send("GET", path, BodyPublishers.noBody());
    }

    @Test
    @DisplayName("path variable is extracted and parsed")
    void pathVariable() throws Exception {
        HttpResponse<String> response = get("/api/v1/fuel-tanks/7");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"data\":{\"id\":7}"));
    }

    @Test
    @DisplayName("literal route wins over the variable route")
    void literalWins() throws Exception {
        assertTrue(get("/api/v1/fuel-tanks/low-stock").body().contains("low stock"));
    }

    @Test
    @DisplayName("encoded path variable is decoded")
    void encodedPathVariable() throws Exception {
        assertTrue(get("/api/v1/suppliers/IOC%20West").body().contains("\"code\":\"IOC West\""));
    }

    @Test
    @DisplayName("query parameters including repeated keys")
    void queryParameters() throws Exception {
        HttpResponse<String> response = get("/api/v1/fuel-tanks?page=3&sort=name,asc&sort=capacity,desc");

        assertTrue(response.body().contains("\"data\":{\"page\":3,\"sorts\":2}"));
    }

    @Test
    @DisplayName("trailing slash reaches the same endpoint")
    void trailingSlash() throws Exception {
        assertEquals(200, get("/api/v1/fuel-tanks/").statusCode());
    }

    @Test
    @DisplayName("non-numeric id is 400, unknown path is 404")
    void clientErrors() throws Exception {
        assertEquals(400, get("/api/v1/fuel-tanks/abc").statusCode());
        assertEquals(404, get("/api/v1/does-not-exist").statusCode());
    }

    @Test
    @DisplayName("wrong method is 405 with an Allow header")
    void methodNotAllowed() throws Exception {
        HttpResponse<String> response = send("DELETE", "/api/v1/fuel-tanks", BodyPublishers.noBody());

        assertEquals(405, response.statusCode());
        assertEquals("GET, HEAD", response.headers().firstValue("Allow").orElse(""));
    }

    @Test
    @DisplayName("HEAD on a GET route returns headers only")
    void head() throws Exception {
        HttpResponse<String> response = send("HEAD", "/api/v1/fuel-tanks/7", BodyPublishers.noBody());

        assertEquals(200, response.statusCode());
        assertEquals("", response.body());
        assertEquals("application/json; charset=UTF-8", response.headers().firstValue("Content-Type").orElse(""));
    }

    @Test
    @DisplayName("unsupported method is 501")
    void unsupportedMethod() throws Exception {
        assertEquals(501, send("TRACE", "/api/v1/fuel-tanks", BodyPublishers.noBody()).statusCode());
    }

    @Test
    @DisplayName("POST body is read; body over the limit is 413")
    void bodyLimits() throws Exception {
        HttpResponse<String> ok = send("POST", "/api/v1/echo", BodyPublishers.ofString("{\"a\":1}"));
        HttpResponse<String> tooLarge = send("POST", "/api/v1/echo",
                BodyPublishers.ofByteArray(new byte[AppConstants.MAX_REQUEST_BODY_BYTES + 1]));

        assertEquals(201, ok.statusCode());
        assertEquals("/api/v1/echo/1", ok.headers().firstValue("Location").orElse(""));
        assertTrue(ok.body().contains("\"bytes\":7"));
        assertEquals(413, tooLarge.statusCode());
        assertTrue(tooLarge.body().contains("PAYLOAD_TOO_LARGE"));
    }
}
