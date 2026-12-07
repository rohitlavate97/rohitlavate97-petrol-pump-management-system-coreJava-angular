package com.petrolpump.scheduling;

import com.petrolpump.repository.auth.InMemoryPasswordResetTokenRepository;
import com.petrolpump.repository.auth.InMemoryRefreshTokenRepository;
import com.petrolpump.repository.auth.RefreshTokenRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduledTasksTest {

    @Test
    @DisplayName("tasks run repeatedly on the scheduler thread until closed")
    void runsRepeatedly() throws Exception {
        CountDownLatch threeRuns = new CountDownLatch(3);
        String[] threadName = new String[1];
        ScheduledTasks tasks = new ScheduledTasks(List.of(new ScheduledTasks.Task("tick", () -> {
            threadName[0] = Thread.currentThread().getName();
            threeRuns.countDown();
        }, Duration.ofMillis(10))));

        tasks.start();
        try {
            assertTrue(threeRuns.await(5, TimeUnit.SECONDS));
            assertTrue(threadName[0].startsWith("ppms-scheduler"), threadName[0]);
        } finally {
            tasks.close();
        }
        assertThrows(IllegalStateException.class, tasks::start, "not restartable");
    }

    @Test
    @DisplayName("a failing run does not cancel later runs")
    void failureDoesNotCancel() throws Exception {
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch survived = new CountDownLatch(1);
        ScheduledTasks tasks = new ScheduledTasks(List.of(new ScheduledTasks.Task("flaky", () -> {
            if (runs.incrementAndGet() == 1) {
                throw new IllegalStateException("database hiccup");
            }
            survived.countDown();
        }, Duration.ofMillis(10))));

        tasks.start();
        try {
            assertTrue(survived.await(5, TimeUnit.SECONDS), "the task ran again after failing");
        } finally {
            tasks.close();
        }
    }

    @Test
    @DisplayName("closing a never-started scheduler is a no-op; intervals must be positive")
    void edges() {
        new ScheduledTasks(List.of()).close();
        assertThrows(IllegalArgumentException.class, () -> new ScheduledTasks.Task("x", () -> { }, Duration.ZERO));
    }

    @Test
    @DisplayName("the cleanup job deletes expired refresh and reset tokens")
    void cleanupJob() {
        Instant now = Instant.parse("2026-11-26T04:30:00Z");
        InMemoryRefreshTokenRepository refresh = new InMemoryRefreshTokenRepository();
        InMemoryPasswordResetTokenRepository reset = new InMemoryPasswordResetTokenRepository();
        refresh.insert(new RefreshTokenRepository.NewRefreshToken(1, "a".repeat(64), UUID.randomUUID(), now.minusSeconds(1), null, null, now));
        refresh.insert(new RefreshTokenRepository.NewRefreshToken(1, "b".repeat(64), UUID.randomUUID(), now.plusSeconds(60), null, null, now));
        reset.insert(1, "c".repeat(64), now.minusSeconds(1), now);

        new TokenCleanupJob(refresh, reset, Clock.fixed(now, ZoneOffset.UTC)).run();

        assertEquals(1, refresh.all().size());
        assertEquals(0, reset.all().size());
    }
}
