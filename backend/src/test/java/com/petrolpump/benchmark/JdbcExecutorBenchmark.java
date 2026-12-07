package com.petrolpump.benchmark;

import com.petrolpump.config.DatabaseConfig;
import com.petrolpump.config.ServerConfig;
import com.petrolpump.database.Database;
import com.petrolpump.database.PostgresDatabaseFactory;
import com.petrolpump.enums.ExecutorType;
import com.petrolpump.repository.jdbc.DataSourceConnectionProvider;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.server.HttpPipeline;
import com.petrolpump.server.HttpServerApplication;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerResponse;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Phase 2's executor comparison repeated with real JDBC: every request runs a 50 ms query
 * ({@code SELECT 1 FROM pg_sleep(0.05)}) through the HikariCP pool. Manual tool (not a JUnit test).
 *
 * <pre>
 * docker compose up -d
 * cd backend
 * PPMS_TEST_DB_URL=jdbc:postgresql://localhost:5432/ppms_test \
 *   mvn test-compile exec:java -Dexec.classpathScope=test \
 *   -Dexec.mainClass=com.petrolpump.benchmark.JdbcExecutorBenchmark \
 *   -Dexec.args="500 50" -Dexec.jvmArgs="-Djdk.tracePinnedThreads=full"
 * </pre>
 *
 * Arguments: requests (default 500), query time in ms (default 50). Each run prints total time,
 * throughput and the highest number of handlers that were inside a query at once. With
 * {@code -Djdk.tracePinnedThreads=full}, the JVM prints a stack trace whenever a virtual thread
 * blocks while pinned to its carrier (e.g. inside {@code synchronized}).
 */
public final class JdbcExecutorBenchmark {

    private JdbcExecutorBenchmark() {
    }

    public static void main(String[] args) throws Exception {
        String url = Objects.requireNonNull(System.getenv("PPMS_TEST_DB_URL"), "set PPMS_TEST_DB_URL");
        int requests = args.length > 0 ? Integer.parseInt(args[0]) : 500;
        int queryMillis = args.length > 1 ? Integer.parseInt(args[1]) : 50;

        System.out.printf("%d requests, each running a %d ms query%n", requests, queryMillis);
        System.out.printf("%-40s %10s %10s %12s%n", "configuration", "total ms", "req/s", "max in DB");
        run("platform 16 threads, pool 10", ExecutorType.PLATFORM, 10, url, requests, queryMillis);
        run("virtual threads,     pool 10", ExecutorType.VIRTUAL, 10, url, requests, queryMillis);
        run("virtual threads,     pool 50", ExecutorType.VIRTUAL, 50, url, requests, queryMillis);
    }

    private static void run(String label, ExecutorType executor, int poolSize, String url, int requests, int queryMillis)
            throws Exception {
        DatabaseConfig config = new DatabaseConfig(url,
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_USERNAME"), "ppms"),
                Objects.requireNonNullElse(System.getenv("PPMS_TEST_DB_PASSWORD"), "ppms_dev_password"),
                poolSize, poolSize, Duration.ofSeconds(30), false);
        AtomicInteger inDatabase = new AtomicInteger();
        AtomicInteger maxInDatabase = new AtomicInteger();
        String sql = "SELECT 1 FROM pg_sleep(" + (queryMillis / 1000.0) + ")";

        try (Database database = new PostgresDatabaseFactory().open(config)) {
            JdbcTemplate jdbc = new JdbcTemplate(new DataSourceConnectionProvider(database.dataSource()));
            Router router = Router.builder().get("/query", request -> {
                maxInDatabase.accumulateAndGet(inDatabase.incrementAndGet(), Math::max);
                try {
                    return ServerResponse.ok("ok", jdbc.queryForLong(sql));
                } finally {
                    inDatabase.decrementAndGet();
                }
            }).build();
            HttpServerApplication server = new HttpServerApplication(
                    new ServerConfig("127.0.0.1", 0, executor, 16, 1000, 1024, 5), HttpPipeline.builder(router).build());
            server.start();
            try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
                URI uri = URI.create("http://127.0.0.1:" + server.port() + "/query");
                fire(client, uri, 20);
                maxInDatabase.set(0);
                long start = System.nanoTime();
                fire(client, uri, requests);
                long millis = (System.nanoTime() - start) / 1_000_000;
                System.out.printf("%-40s %10d %10.0f %12d%n", label, millis, requests * 1000.0 / millis, maxInDatabase.get());
            } finally {
                server.stop();
            }
        }
    }

    private static void fire(HttpClient client, URI uri, int count) {
        List<CompletableFuture<HttpResponse<Void>>> futures = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            futures.add(client.sendAsync(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(120)).build(),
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
