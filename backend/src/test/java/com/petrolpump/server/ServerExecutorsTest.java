package com.petrolpump.server;

import com.petrolpump.config.ServerConfig;
import com.petrolpump.enums.ExecutorType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerExecutorsTest {

    private static ServerConfig config(ExecutorType type) {
        return new ServerConfig("127.0.0.1", 0, type, 3, 7, 0, 1);
    }

    @Test
    @DisplayName("platform executor is a fixed pool with a bounded queue and caller-runs policy")
    void platformPoolShape() {
        ThreadPoolExecutor pool = (ThreadPoolExecutor) ServerExecutors.create(config(ExecutorType.PLATFORM));
        try {
            assertEquals(3, pool.getCorePoolSize());
            assertEquals(3, pool.getMaximumPoolSize());
            assertEquals(7, pool.getQueue().remainingCapacity());
            assertTrue(pool.getRejectedExecutionHandler() instanceof ThreadPoolExecutor.CallerRunsPolicy);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("platform tasks run on named worker threads")
    void platformThreadNames() throws Exception {
        ExecutorService pool = ServerExecutors.create(config(ExecutorType.PLATFORM));
        try {
            Future<String> name = pool.submit(() -> Thread.currentThread().getName());

            assertTrue(name.get(2, TimeUnit.SECONDS).startsWith(ServerExecutors.PLATFORM_THREAD_PREFIX));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("when workers and queue are full the submitting thread runs the task (back-pressure)")
    void callerRunsWhenSaturated() throws Exception {
        ThreadPoolExecutor pool = ServerExecutors.boundedPlatformPool(1, 1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            pool.execute(() -> await(release));   // occupies the only worker
            pool.execute(() -> await(release));   // fills the queue
            AtomicReference<String> ranOn = new AtomicReference<>();

            pool.execute(() -> ranOn.set(Thread.currentThread().getName()));   // saturated

            assertEquals(Thread.currentThread().getName(), ranOn.get());
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("virtual executor runs each task on a named virtual thread")
    void virtualThreads() throws Exception {
        ExecutorService executor = ServerExecutors.create(config(ExecutorType.VIRTUAL));
        try {
            Future<Boolean> isVirtual = executor.submit(() -> Thread.currentThread().isVirtual()
                    && Thread.currentThread().getName().startsWith(ServerExecutors.VIRTUAL_THREAD_PREFIX));

            assertTrue(isVirtual.get(2, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("graceful shutdown waits for running tasks that finish in time")
    void gracefulShutdownCompletes() {
        ExecutorService pool = ServerExecutors.boundedPlatformPool(2, 2);
        pool.execute(() -> sleep(100));

        assertTrue(ServerExecutors.shutdownGracefully(pool, Duration.ofSeconds(2)));
        assertTrue(pool.isTerminated());
    }

    @Test
    @DisplayName("graceful shutdown interrupts tasks that exceed the timeout")
    void gracefulShutdownInterrupts() {
        ExecutorService pool = ServerExecutors.boundedPlatformPool(1, 1);
        pool.execute(() -> sleep(10_000));

        assertFalse(ServerExecutors.shutdownGracefully(pool, Duration.ofMillis(100)));
        assertTrue(pool.isShutdown());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
