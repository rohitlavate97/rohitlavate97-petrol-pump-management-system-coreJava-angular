# Request Executor Comparison: Platform Pool vs Virtual Threads

Phase 2 supports two executors for HTTP handlers, selected with `server.executor`
(`PPMS_SERVER_EXECUTOR`):

| | `platform` (default) | `virtual` |
|---|---|---|
| Implementation | `ThreadPoolExecutor`, fixed size, `ArrayBlockingQueue`, `CallerRunsPolicy` | `Executors.newThreadPerTaskExecutor(Thread.ofVirtual()...)` |
| Max concurrent handlers | `server.thread-pool-size` (+1 when the dispatcher runs a task under back-pressure) | Effectively unbounded |
| Cost per thread | ~1 MB reserved stack, OS scheduling | A few hundred bytes to KB on the heap |
| Blocking I/O | Blocks an OS thread | Unmounts from the carrier thread; the carrier serves other virtual threads |
| Overload behaviour | Queue, then back-pressure on the dispatcher | Accepts everything; limits must come from elsewhere (DB pool, rate limiter) |

## Measurement

`backend/src/test/java/com/petrolpump/benchmark/ExecutorComparisonBenchmark.java`
sends N concurrent requests to a handler that sleeps to simulate a blocking database
call. Results from the development sandbox (1 CPU, Java 21, 500 requests, 100 ms I/O,
two runs each):

| Executor | Total time | Throughput | Max concurrent handlers |
|----------|-----------:|-----------:|------------------------:|
| platform (16 threads, queue 100) | 3,090–3,105 ms | ~160 req/s | 17 |
| virtual (thread per request) | 404–450 ms | ~1,100–1,240 req/s | 402–419 |

Interpretation:

- **Platform:** 500 requests ÷ 16 workers × 100 ms ≈ 3.1 s — throughput is exactly
  `threads / latency`. Max concurrency 17 confirms the pool bound plus one task run by
  the dispatcher thread under `CallerRunsPolicy`.
- **Virtual:** almost all requests wait concurrently, so total time approaches one
  latency period plus overhead. Roughly 7× faster *for this workload*.

Reproduce on your machine (numbers will differ):

```bash
cd backend
mvn test-compile exec:java -Dexec.classpathScope=test \
    -Dexec.mainClass=com.petrolpump.benchmark.ExecutorComparisonBenchmark \
    -Dexec.args="500 100"
```

## Why the default stays `platform` for now

1. **The database becomes the real limit.** From Phase 6 every request that touches data
   needs a HikariCP connection, and the pool will be around 10 connections. With virtual
   threads, 400 concurrent requests would simply queue on the connection pool instead of
   the thread pool — throughput is still bounded by `connections / query latency`.
   Virtual threads help when requests block on *many independent* resources, not one
   small pool.
2. **Pinning in Java 21.** A virtual thread blocking inside a `synchronized` block pins its
   carrier thread (fixed in Java 24, JEP 491). The PostgreSQL driver (42.6+) and HikariCP
   have largely moved to `ReentrantLock`, but this needs verifying under load
   (`-Djdk.tracePinnedThreads=full`) once JDBC is in place.
3. **Predictable overload behaviour.** A bounded pool degrades gracefully; with virtual
   threads, admission control must be added elsewhere (Phase 26 rate limiting).
4. **Learning order.** `ThreadPoolExecutor` internals (core/max size, queue, rejection
   policies) are core interview material and come first.

The comparison is repeated in Phase 6B with real JDBC calls and in Phase 26 with
realistic load, and the default is revisited then.

## Phase 6C: the comparison with real JDBC

`backend/src/test/java/com/petrolpump/benchmark/JdbcExecutorBenchmark.java` repeats the
experiment with every request running a 50 ms PostgreSQL query (`SELECT 1 FROM pg_sleep(0.05)`)
through HikariCP, in three configurations:

| Configuration | Prediction (theory, not a measurement) | Bottleneck |
|---------------|-----------------------------------------|------------|
| Platform pool, 16 threads, DB pool 10 | ≈ 500 ÷ 10 × 50 ms ≈ **2.5 s**, max 10 in DB | DB pool |
| Virtual threads, DB pool 10 | ≈ **2.5 s**, max 10 in DB — no gain | DB pool |
| Virtual threads, DB pool 50 | ≈ 500 ÷ 50 × 50 ms ≈ **0.5 s**, max 50 in DB | DB pool / PostgreSQL |

The point of the experiment: once every request needs a database connection, throughput is
`pool size ÷ query time` **whatever the thread model**. Virtual threads only help after the
connection pool (and PostgreSQL's capacity to run queries in parallel) is enlarged — and a bigger
pool is a database-sizing decision, not a free win.

Run it on a machine with Docker (the development sandbox has no PostgreSQL):

```bash
docker compose up -d
cd backend
PPMS_TEST_DB_URL=jdbc:postgresql://localhost:5432/ppms_test \
  mvn test-compile exec:java -Dexec.classpathScope=test \
  -Dexec.mainClass=com.petrolpump.benchmark.JdbcExecutorBenchmark \
  -Dexec.args="500 50" -Dexec.jvmArgs="-Djdk.tracePinnedThreads=full"
```

`-Djdk.tracePinnedThreads=full` prints a stack trace whenever a virtual thread blocks while pinned
to its carrier thread (Java 21: inside `synchronized`). The PostgreSQL driver (42.6+) and
HikariCP 6 use `ReentrantLock` on their hot paths, so no traces are expected; any that appear
identify the code to fix before enabling virtual threads.

| Measured on | Platform / pool 10 | Virtual / pool 10 | Virtual / pool 50 | Pinning traces |
|-------------|-------------------:|------------------:|------------------:|----------------|
| *(fill in after running)* | | | | |

**Decision (unchanged):** the default stays `platform`. Phase 26 revisits it with realistic load
and the measured numbers above.
