package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NamedThreadFactoryTest {

    @Test
    @DisplayName("names threads with the prefix and an increasing counter")
    void namesThreads() {
        NamedThreadFactory factory = new NamedThreadFactory("worker-", false);

        assertEquals("worker-1", factory.newThread(() -> { }).getName());
        assertEquals("worker-2", factory.newThread(() -> { }).getName());
    }

    @Test
    @DisplayName("applies the daemon flag and installs an uncaught exception handler")
    void daemonAndHandler() {
        Thread daemon = new NamedThreadFactory("d-", true).newThread(() -> { });
        Thread normal = new NamedThreadFactory("n-", false).newThread(() -> { });

        assertTrue(daemon.isDaemon());
        assertFalse(normal.isDaemon());
        assertNotNull(normal.getUncaughtExceptionHandler());
    }
}
