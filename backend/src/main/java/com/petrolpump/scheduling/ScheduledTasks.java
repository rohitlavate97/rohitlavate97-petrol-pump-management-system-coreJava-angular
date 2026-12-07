package com.petrolpump.scheduling;

import com.petrolpump.server.NamedThreadFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Runs periodic tasks on one daemon thread.
 *
 * <ul>
 *   <li><b>Fixed delay</b>, not fixed rate: the next run starts an interval after the previous one
 *       finished, so a slow run can never pile up overlapping executions.</li>
 *   <li><b>Every task is guarded:</b> if a periodic task throws, {@code ScheduledExecutorService}
 *       silently cancels all its future runs - one database hiccup would stop the cleanup forever.
 *       Guarded tasks log the failure and run again next time.</li>
 *   <li>Started explicitly with the application (not in a constructor) and stopped on close.</li>
 * </ul>
 */
public final class ScheduledTasks implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ScheduledTasks.class);
    private static final Duration SHUTDOWN_WAIT = Duration.ofSeconds(5);

    /** A named periodic action; the first run happens one interval after start. */
    public record Task(String name, Runnable action, Duration interval) {

        public Task {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(interval, "interval");
            if (interval.isNegative() || interval.isZero()) {
                throw new IllegalArgumentException("interval must be positive");
            }
        }
    }

    private final List<Task> tasks;
    private ScheduledExecutorService executor;

    public ScheduledTasks(List<Task> tasks) {
        this.tasks = List.copyOf(tasks);
    }

    public synchronized void start() {
        if (executor != null) {
            throw new IllegalStateException("Scheduled tasks already started");
        }
        executor = Executors.newSingleThreadScheduledExecutor(new NamedThreadFactory("ppms-scheduler", true));
        for (Task task : tasks) {
            long millis = task.interval().toMillis();
            executor.scheduleWithFixedDelay(guarded(task), millis, millis, TimeUnit.MILLISECONDS);
            log.info("Scheduled task '{}' every {}", task.name(), task.interval());
        }
    }

    /** Catches and logs failures so the executor keeps scheduling the task. Errors still propagate. */
    static Runnable guarded(Task task) {
        return () -> {
            try {
                task.action().run();
            } catch (RuntimeException e) {
                log.error("Scheduled task '{}' failed; it will run again in {}", task.name(), task.interval(), e);
            }
        };
    }

    @Override
    public synchronized void close() {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
