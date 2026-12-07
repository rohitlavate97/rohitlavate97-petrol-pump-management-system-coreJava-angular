package com.petrolpump.server;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.controller.health.HealthController;
import com.petrolpump.service.health.DefaultHealthService;
import com.petrolpump.enums.Environment;
import com.petrolpump.enums.ExecutorType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests: a real HttpServer on an OS-assigned port, called over TCP with
 * the JDK {@link HttpClient}.
 */
class HttpServerApplicationTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    private HttpServerApplication app;

    static ServerConfig config(ExecutorType type) {
        return new ServerConfig("127.0.0.1", 0, type, 4, 50, 0, 2);
    }

    static Router healthRoute() {
        Router.Builder routes = Router.builder();
        new HealthController(new DefaultHealthService(new ApplicationInfo("PPMS", "test", Environment.TEST),
                Clock.systemUTC(), List.of())).registerRoutes(routes);
        return routes.build();
    }

    static HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @AfterEach
    void tearDown() {
        if (app != null) {
            app.stop();
        }
    }

    @Test
    @DisplayName("serves the health endpoint on an OS-assigned port")
    void servesHealth() throws Exception {
        app = new HttpServerApplication(config(ExecutorType.PLATFORM), HttpPipeline.builder(healthRoute()).build());
        app.start();

        HttpResponse<String> response = get(app.port(), HealthController.PATH);

        assertTrue(app.port() > 0);
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"status\":\"UP\""));
        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""));
    }

    @Test
    @DisplayName("serves requests with the virtual-thread executor too")
    void servesWithVirtualThreads() throws Exception {
        app = new HttpServerApplication(config(ExecutorType.VIRTUAL), HttpPipeline.builder(healthRoute()).build());
        app.start();

        assertEquals(200, get(app.port(), HealthController.PATH).statusCode());
    }

    @Test
    @DisplayName("unknown path returns 404 JSON")
    void unknownPath() throws Exception {
        app = new HttpServerApplication(config(ExecutorType.PLATFORM), HttpPipeline.builder(healthRoute()).build());
        app.start();

        HttpResponse<String> response = get(app.port(), "/api/v1/unknown");

        assertEquals(404, response.statusCode());
        assertTrue(response.body().contains("ROUTE_NOT_FOUND"));
    }

    @Test
    @DisplayName("starting twice is rejected")
    void doubleStart() {
        app = new HttpServerApplication(config(ExecutorType.PLATFORM), HttpPipeline.builder(healthRoute()).build());
        app.start();

        assertThrows(IllegalStateException.class, app::start);
    }

    @Test
    @DisplayName("binding a port that is already in use fails with a clear exception")
    void portInUse() {
        app = new HttpServerApplication(config(ExecutorType.PLATFORM), HttpPipeline.builder(healthRoute()).build());
        app.start();
        ServerConfig samePort = new ServerConfig("127.0.0.1", app.port(), ExecutorType.PLATFORM, 2, 10, 0, 0);

        assertThrows(UncheckedIOException.class, () -> new HttpServerApplication(samePort, HttpPipeline.builder(Router.builder().build()).build()).start());
    }

    @Test
    @DisplayName("after stop the port no longer accepts connections; stop is idempotent")
    void stopReleasesPort() {
        app = new HttpServerApplication(config(ExecutorType.PLATFORM), HttpPipeline.builder(healthRoute()).build());
        app.start();
        int port = app.port();

        app.stop();
        app.stop();

        assertFalse(app.isRunning());
        assertThrows(IOException.class, () -> get(port, HealthController.PATH));
    }
}
