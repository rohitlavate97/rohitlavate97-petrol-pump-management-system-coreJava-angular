package com.petrolpump.benchmark;

import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.RequestHandler;
import com.petrolpump.server.Router;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manual benchmark comparing the platform thread pool with virtual threads.
 *
 * <p>Not a JUnit test (the class name does not end in {@code Test}), so builds never run it.
 * Each request sleeps to simulate a blocking database call - the workload where the two
 * executors differ most. Run from {@code backend/}:
 *
 * <pre>
 * mvn test-compile exec:java -Dexec.classpathScope=test \
 *     -Dexec.mainClass=com.petrolpump.benchmark.ExecutorComparisonBenchmark \
 *     -Dexec.args="500 100"
 * </pre>
 *
 * Arguments: number of concurrent requests (default 500), simulated I/O in ms (default 100).
 * This is a rough illustration, not a rigorous benchmark (no JMH, no warm-up isolation).
 */
public final class ExecutorComparisonBenchmark {

    private ExecutorComparisonBenchmark() {
    }

    public static void main(String[] args) throws Exception {
        int requests = args.length > 0 ? Integer.parseInt(args[0]) : 500;
        int ioMillis = args.length > 1 ? Integer.parseInt(args[1]) : 100;

        System.out.printf("%d concurrent requests, %d ms simulated blocking I/O each%n", requests, ioMillis);
        System.out.printf("%-34s %10s %12s %10s%n", "executor", "total ms", "req/s", "max conc.");
        run("platform (16 threads, queue 100)", ExecutorType.PLATFORM, requests, ioMillis);
        run("virtual (thread per request)", ExecutorType.VIRTUAL, requests, ioMillis);
    }

    private static void run(String label, ExecutorType type, int requests, int ioMillis) throws Exception {
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        RequestHandler blocking = request -> {
            maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            try {
                Thread.sleep(ioMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                inFlight.decrementAndGet();
            }
            return ServerResponse.ok("ok", null);
        };

        HttpServerApplication server = new HttpServerApplication(
                new ServerConfig("127.0.0.1", 0, type, 16, 100, 1024, 5), HttpPipeline.builder(Router.builder().get("/io", blocking).build()).build());
        server.start();
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            URI uri = URI.create("http://127.0.0.1:" + server.port() + "/io");
            fire(client, uri, 20);   // warm-up: JIT, connection setup

            maxInFlight.set(0);
            long start = System.nanoTime();
            fire(client, uri, requests);
            long millis = (System.nanoTime() - start) / 1_000_000;

            System.out.printf("%-34s %10d %12.0f %10d%n",
                    label, millis, requests * 1000.0 / millis, maxInFlight.get());
        } finally {
            server.stop();
        }
    }

    private static void fire(HttpClient client, URI uri, int count) {
        List<CompletableFuture<HttpResponse<Void>>> futures = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            futures.add(client.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).build(),
                    HttpResponse.BodyHandlers.discarding()));
        }
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
        for (CompletableFuture<HttpResponse<Void>> future : futures) {
            if (future.join().statusCode() != 200) {
                throw new IllegalStateException("Unexpected status " + future.join().statusCode());
            }
        }
    }
}
