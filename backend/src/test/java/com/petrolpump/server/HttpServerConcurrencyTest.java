package com.petrolpump.server;

import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpServerConcurrencyTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    private HttpServerApplication app;

    @AfterEach
    void tearDown() {
        if (app != null) {
            app.stop();
        }
    }

    private static HttpRequest request(int port, String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .build();
    }

    @Test
    @DisplayName("handles many concurrent requests on the bounded worker pool without exceeding it")
    void concurrentRequests() throws Exception {
        int poolSize = 4;
        int requests = 40;
        Set<String> workerThreads = ConcurrentHashMap.newKeySet();
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        RequestHandler slow = request -> {
            workerThreads.add(Thread.currentThread().getName());
            int now = inFlight.incrementAndGet();
            maxInFlight.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                inFlight.decrementAndGet();
            }
            return ServerResponse.ok("ok", null);
        };
        app = new HttpServerApplication(
                new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, poolSize, 100, 0, 2), HttpPipeline.builder(Router.builder().get("/slow", slow).build()).build());
        app.start();

        List<CompletableFuture<HttpResponse<String>>> futures = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            futures.add(CLIENT.sendAsync(request(app.port(), "/slow"), HttpResponse.BodyHandlers.ofString()));
        }
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(30, TimeUnit.SECONDS);

        for (CompletableFuture<HttpResponse<String>> future : futures) {
            assertEquals(200, future.join().statusCode());
        }
        // Back-pressure may let the dispatcher thread run a request (CallerRunsPolicy),
        // so allow pool size + 1; everything else must be a named pool worker.
        assertTrue(maxInFlight.get() <= poolSize + 1, "max in flight was " + maxInFlight.get());
        assertTrue(workerThreads.stream().filter(n -> n.startsWith("ppms-http-")).count() <= poolSize);
    }

    @Test
    @DisplayName("stop lets an in-flight request finish within the grace period")
    void gracefulShutdownCompletesInFlightRequest() throws Exception {
        CountDownLatch handlerEntered = new CountDownLatch(1);
        RequestHandler slow = request -> {
            handlerEntered.countDown();
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ServerResponse.ok("finished", null);
        };
        app = new HttpServerApplication(
                new ServerConfig("127.0.0.1", 0, ExecutorType.PLATFORM, 2, 10, 0, 5), HttpPipeline.builder(Router.builder().get("/slow", slow).build()).build());
        app.start();

        CompletableFuture<HttpResponse<String>> pending =
                CLIENT.sendAsync(request(app.port(), "/slow"), HttpResponse.BodyHandlers.ofString());
        assertTrue(handlerEntered.await(5, TimeUnit.SECONDS), "request never reached the handler");

        app.stop();   // blocks until the in-flight exchange completes (or 5 s pass)

        HttpResponse<String> response = pending.get(5, TimeUnit.SECONDS);
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("finished"));
    }
}
