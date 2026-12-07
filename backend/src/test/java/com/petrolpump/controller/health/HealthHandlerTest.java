package com.petrolpump.controller.health;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.enums.Environment;
import com.petrolpump.server.HttpResponsesTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HealthHandlerTest {

    /** A clock the test can move forward. */
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-11-16T04:30:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private final HealthHandler handler =
            new HealthHandler(new ApplicationInfo("PPMS", "0.1.0", Environment.TEST), clock);

    @Test
    @DisplayName("GET returns 200 with status, identity and uptime")
    void healthy() throws Exception {
        clock.advance(Duration.ofSeconds(90));

        HttpResponsesTestSupport.Result result = HttpResponsesTestSupport.call(handler, "GET", HealthHandler.PATH);

        assertEquals(200, result.status());
        assertTrue(result.body().contains("\"status\":\"UP\""));
        assertTrue(result.body().contains("\"version\":\"0.1.0\""));
        assertTrue(result.body().contains("\"environment\":\"TEST\""));
        assertTrue(result.body().contains("\"uptimeSeconds\":90"));
    }

    @Test
    @DisplayName("other methods get 405 with an Allow header")
    void methodNotAllowed() throws Exception {
        HttpResponsesTestSupport.Result result = HttpResponsesTestSupport.call(handler, "POST", HealthHandler.PATH);

        assertEquals(405, result.status());
        assertEquals("GET", result.header("Allow"));
        assertTrue(result.body().contains("METHOD_NOT_ALLOWED"));
    }
}
