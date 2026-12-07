package com.petrolpump.controller.health;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.enums.Environment;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.HttpMethod;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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

    @Test
    @DisplayName("returns 200 with status, identity and uptime")
    void healthy() {
        MutableClock clock = new MutableClock();
        HealthHandler handler = new HealthHandler(new ApplicationInfo("PPMS", "0.1.0", Environment.TEST), clock);
        clock.advance(Duration.ofSeconds(90));

        ServerResponse response = handler.handle(
                new ServerRequest(new FakeHttpExchange("GET", HealthHandler.PATH), HttpMethod.GET, Map.of(), 1024));

        assertEquals(200, response.status());
        ServerResponse.SuccessBody body = assertInstanceOf(ServerResponse.SuccessBody.class, response.body());
        assertEquals("Service is healthy", body.message());
        assertTrue(body.dataJson().contains("\"status\":\"UP\""));
        assertTrue(body.dataJson().contains("\"version\":\"0.1.0\""));
        assertTrue(body.dataJson().contains("\"environment\":\"TEST\""));
        assertTrue(body.dataJson().contains("\"uptimeSeconds\":90"));
    }

    @Test
    @DisplayName("path lives under the API base path")
    void path() {
        assertEquals("/api/v1/health", HealthHandler.PATH);
    }
}
