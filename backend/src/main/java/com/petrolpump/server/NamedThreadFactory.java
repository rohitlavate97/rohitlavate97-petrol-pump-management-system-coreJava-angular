package com.petrolpump.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates platform threads named {@code <prefix><n>} (e.g. {@code ppms-http-3}).
 *
 * <p>Meaningful thread names show up in logs and thread dumps, which makes it easy to tell
 * request workers apart from JDK or library threads. An {@link AtomicInteger} keeps the
 * counter correct when the pool creates threads concurrently.
 */
public final class NamedThreadFactory implements ThreadFactory {

    private static final Logger log = LoggerFactory.getLogger(NamedThreadFactory.class);

    private final String prefix;
    private final boolean daemon;
    private final AtomicInteger counter = new AtomicInteger(1);

    public NamedThreadFactory(String prefix, boolean daemon) {
        this.prefix = Objects.requireNonNull(prefix, "prefix");
        this.daemon = daemon;
    }

    @Override
    public Thread newThread(Runnable task) {
        Thread thread = new Thread(task, prefix + counter.getAndIncrement());
        thread.setDaemon(daemon);
        // Last-resort logging: an exception escaping a task would otherwise only reach stderr.
        thread.setUncaughtExceptionHandler((t, e) -> log.error("Uncaught exception in thread {}", t.getName(), e));
        return thread;
    }
}
