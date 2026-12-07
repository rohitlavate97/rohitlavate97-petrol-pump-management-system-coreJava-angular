package com.petrolpump.server;

import com.petrolpump.config.ServerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Factory and lifecycle helpers for the executors that run HTTP request handlers.
 */
public final class ServerExecutors {

    private static final Logger log = LoggerFactory.getLogger(ServerExecutors.class);

    static final String PLATFORM_THREAD_PREFIX = "ppms-http-";
    static final String VIRTUAL_THREAD_PREFIX = "ppms-vt-";

    private ServerExecutors() {
        throw new AssertionError("Utility class");
    }

    public static ExecutorService create(ServerConfig config) {
        Objects.requireNonNull(config, "config");
        return switch (config.executorType()) {
            case PLATFORM -> boundedPlatformPool(config.threadPoolSize(), config.queueCapacity());
            case VIRTUAL -> virtualThreadPerTask();
        };
    }

    /**
     * Fixed-size pool with a bounded queue.
     *
     * <ul>
     *   <li>core = max = {@code threads}: a fixed number of workers, created lazily.</li>
     *   <li>{@link ArrayBlockingQueue}: bounded, so a traffic spike cannot exhaust memory
     *       the way an unbounded {@code LinkedBlockingQueue} (used by
     *       {@code Executors.newFixedThreadPool}) can.</li>
     *   <li>{@link ThreadPoolExecutor.CallerRunsPolicy}: when workers and queue are full,
     *       the submitting thread runs the task itself. Here that is the HttpServer
     *       dispatcher thread, which therefore stops accepting new connections until it
     *       finishes — natural back-pressure; new connections wait in the OS backlog.</li>
     * </ul>
     */
    static ThreadPoolExecutor boundedPlatformPool(int threads, int queueCapacity) {
        return new ThreadPoolExecutor(
                threads,
                threads,
                60, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                new NamedThreadFactory(PLATFORM_THREAD_PREFIX, false),
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    /**
     * One new virtual thread per task. Virtual threads are cheap (no OS thread per task),
     * so pooling them is pointless; blocking I/O unmounts the virtual thread from its
     * carrier thread instead of blocking an OS thread.
     */
    static ExecutorService virtualThreadPerTask() {
        return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name(VIRTUAL_THREAD_PREFIX, 1).factory());
    }

    /**
     * Two-step shutdown: stop accepting tasks and wait up to {@code timeout} for running
     * ones, then interrupt whatever is still running.
     *
     * @return {@code true} if all tasks finished within the timeout
     */
    public static boolean shutdownGracefully(ExecutorService executor, Duration timeout) {
        executor.shutdown();
        try {
            if (executor.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                return true;
            }
            log.warn("Executor did not finish within {} ms; interrupting remaining tasks", timeout.toMillis());
            executor.shutdownNow();
            executor.awaitTermination(1, TimeUnit.SECONDS);
            return false;
        } catch (InterruptedException e) {
            executor.shutdownNow();
            // Restore the flag so callers further up the stack can see the interruption.
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
