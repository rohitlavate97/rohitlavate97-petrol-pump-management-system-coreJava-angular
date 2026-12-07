package com.petrolpump;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.config.CorsConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.Environment;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.exception.ConfigurationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetrolPumpApplicationTest {

    private PetrolPumpApplication application;

    private static PetrolPumpApplication newApplication(int port) {
        return new PetrolPumpApplication(
                new ApplicationInfo("PPMS", "test", Environment.TEST),
                new ServerConfig("127.0.0.1", port, ExecutorType.PLATFORM, 2, 10, 0, 0),
                new CorsConfig(Set.of("http://localhost:4200"), CorsConfig.DEFAULT_METHODS,
                        CorsConfig.DEFAULT_ALLOWED_HEADERS, CorsConfig.DEFAULT_EXPOSED_HEADERS, true, 600));
    }

    @BeforeEach
    void setUp() {
        application = newApplication(0);
    }

    @AfterEach
    void tearDown() {
        application.stop();
    }

    @Test
    @DisplayName("start runs the HTTP server and serves the health endpoint")
    void startServesHealth() throws Exception {
        application.start();

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + application.port() + "/api/v1/health")).build(),
                HttpResponse.BodyHandlers.ofString());

        assertTrue(application.isRunning());
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"application\":\"PPMS\""));
    }

    @Test
    @DisplayName("the running application applies the global middleware")
    void middlewareIsWired() throws Exception {
        application.start();

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + application.port() + "/api/v1/health"))
                        .header("Origin", "http://localhost:4200")
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertTrue(response.headers().firstValue("X-Request-Id").isPresent());
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals("http://localhost:4200", response.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
    }

    @Test
    @DisplayName("starting twice is rejected")
    void doubleStartRejected() {
        application.start();

        assertThrows(IllegalStateException.class, application::start);
    }

    @Test
    @DisplayName("stop is idempotent and safe before start")
    void stopIsIdempotent() {
        assertDoesNotThrow(application::stop);

        application.start();
        application.stop();
        application.stop();

        assertFalse(application.isRunning());
    }

    @Test
    @DisplayName("failed start (port in use) leaves the application not running")
    void failedStartResetsState() {
        application.start();
        PetrolPumpApplication second = newApplication(application.port());

        assertThrows(UncheckedIOException.class, second::start);
        assertFalse(second.isRunning());
    }

    @Test
    @DisplayName("builds from properties")
    void fromProperties() {
        PetrolPumpApplication app = PetrolPumpApplication.fromProperties(ApplicationProperties.of(Map.of(
                "app.name", "PPMS", "app.version", "0.1.0", "app.environment", "prod",
                "server.port", "9090")));

        assertEquals(Environment.PROD, app.applicationInfo().environment());
        assertEquals(9090, app.serverConfig().port());
    }

    @Test
    @DisplayName("invalid configuration fails fast")
    void invalidConfiguration() {
        assertThrows(ConfigurationException.class, () -> PetrolPumpApplication.fromProperties(
                ApplicationProperties.of(Map.of("app.version", "0.1.0"))));
    }
}
