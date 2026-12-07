package com.petrolpump;

import com.petrolpump.config.ApplicationProperties;
import com.petrolpump.database.TestDatabases;
import com.petrolpump.enums.Environment;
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
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PetrolPumpApplicationTest {

    /** Base64 of the 32 ASCII bytes "test-only-jwt-secret-32-bytes!!!" - tests only. */
    static final String TEST_JWT_SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";

    private PetrolPumpApplication application;

    static Map<String, String> testProperties(int port) {
        Map<String, String> properties = new HashMap<>(Map.of(
                "app.name", "PPMS", "app.version", "test", "app.environment", "test",
                "server.host", "127.0.0.1", "server.port", Integer.toString(port),
                "server.thread-pool-size", "2", "server.queue-capacity", "10", "server.shutdown-grace-seconds", "0",
                "cors.allowed-origins", "http://localhost:4200"));
        properties.putAll(Map.of(
                "db.url", "jdbc:postgresql://localhost:5432/ppms_test",
                "db.username", "ppms",
                "db.password", "test-password",
                "security.bcrypt-cost", "4",
                "security.jwt-secret", TEST_JWT_SECRET));
        return properties;
    }

    private static PetrolPumpApplication newApplication(int port) {
        return new PetrolPumpApplication(new ApplicationContext(
                ApplicationProperties.of(testProperties(port)), Clock.systemUTC(), TestDatabases.healthy()));
    }

    @BeforeEach
    void setUp() {
        application = newApplication(0);
    }

    @AfterEach
    void tearDown() {
        application.stop();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + application.port() + path))
                        .header("Origin", "http://localhost:4200")
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("start serves the health endpoint through the full pipeline")
    void startServesHealth() throws Exception {
        application.start();

        HttpResponse<String> response = get("/api/v1/health");

        assertTrue(application.isRunning());
        assertEquals(200, response.statusCode(), response.body());
        assertTrue(response.body().contains("\"application\":\"PPMS\""));
        assertTrue(response.body().contains("\"name\":\"diskSpace\""));
        assertTrue(response.body().contains("{\"name\":\"database\",\"status\":\"UP\",\"detail\":\"Connection valid\"}"),
                response.body());
        assertTrue(response.headers().firstValue("X-Request-Id").isPresent());
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals("http://localhost:4200", response.headers().firstValue("Access-Control-Allow-Origin").orElse(""));
    }

    @Test
    @DisplayName("lifecycle: NEW -> RUNNING -> STOPPED, no restart")
    void lifecycle() {
        assertEquals(PetrolPumpApplication.State.NEW, application.state());
        application.start();
        assertEquals(PetrolPumpApplication.State.RUNNING, application.state());
        assertThrows(IllegalStateException.class, application::start);

        application.stop();

        assertEquals(PetrolPumpApplication.State.STOPPED, application.state());
        assertThrows(IllegalStateException.class, application::start);
    }

    @Test
    @DisplayName("stop is idempotent and safe before start")
    void stopIsIdempotent() {
        assertDoesNotThrow(application::stop);
        assertDoesNotThrow(application::stop);
        assertFalse(application.isRunning());
    }

    @Test
    @DisplayName("failed start (port in use) leaves the application stopped")
    void failedStartStops() {
        application.start();
        PetrolPumpApplication second = newApplication(application.port());

        assertThrows(UncheckedIOException.class, second::start);
        assertEquals(PetrolPumpApplication.State.STOPPED, second.state());
    }

    @Test
    @DisplayName("builds from properties")
    void fromProperties() {
        Map<String, String> properties = testProperties(9090);
        properties.put("app.environment", "prod");
        properties.put("security.bcrypt-cost", "12");   // production refuses the fast test cost
        properties.put("security.password-reset.url", "https://pump.example/reset-password");   // https required in prod

        PetrolPumpApplication app = new PetrolPumpApplication(
                new ApplicationContext(ApplicationProperties.of(properties), Clock.systemUTC(), TestDatabases.healthy()));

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
