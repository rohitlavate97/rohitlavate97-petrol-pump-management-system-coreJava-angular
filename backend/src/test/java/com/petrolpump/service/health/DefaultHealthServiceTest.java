package com.petrolpump.service.health;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.dto.health.HealthResponse;
import com.petrolpump.enums.Environment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Collaborators (indicators) are Mockito mocks: the service is tested in isolation. */
class DefaultHealthServiceTest {

    private static final ApplicationInfo INFO = new ApplicationInfo("PPMS", "0.1.0", Environment.TEST);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T04:30:00Z"), ZoneOffset.UTC);

    private HealthIndicator database;
    private HealthIndicator disk;

    @BeforeEach
    void setUp() {
        database = mock(HealthIndicator.class);
        disk = mock(HealthIndicator.class);
        when(database.name()).thenReturn("database");
        when(disk.name()).thenReturn("diskSpace");
    }

    private HealthResponse health() {
        return new DefaultHealthService(INFO, CLOCK, List.of(database, disk)).health();
    }

    @Test
    @DisplayName("UP when every indicator is UP; each indicator is checked once")
    void allUp() {
        when(database.check()).thenReturn(HealthCheckResult.up("database", null));
        when(disk.check()).thenReturn(HealthCheckResult.up("diskSpace", "5120 MB free"));

        HealthResponse response = health();

        assertEquals("UP", response.status());
        assertEquals(List.of(new HealthResponse.ComponentHealth("database", "UP", null),
                new HealthResponse.ComponentHealth("diskSpace", "UP", "5120 MB free")), response.components());
        verify(database, times(1)).check();
        verify(disk, times(1)).check();
    }

    @Test
    @DisplayName("DOWN when any indicator is DOWN")
    void oneDown() {
        when(database.check()).thenReturn(HealthCheckResult.down("database", "Connection refused"));
        when(disk.check()).thenReturn(HealthCheckResult.up("diskSpace", null));

        assertEquals("DOWN", health().status());
    }

    @Test
    @DisplayName("an indicator that throws is reported DOWN without leaking the exception message")
    void throwingIndicator() {
        when(database.check()).thenThrow(new IllegalStateException("password=hunter2 rejected by db-prod-7"));
        when(disk.check()).thenReturn(HealthCheckResult.up("diskSpace", null));

        HealthResponse response = health();

        assertEquals("DOWN", response.status());
        assertEquals(new HealthResponse.ComponentHealth("database", "DOWN", "Check failed; see server logs"),
                response.components().get(0));
    }

    @Test
    @DisplayName("no indicators means UP; identity and uptime come from config and clock")
    void noIndicators() {
        HealthResponse response = new DefaultHealthService(INFO, CLOCK, List.of()).health();

        assertEquals(new HealthResponse("UP", "PPMS", "0.1.0", "TEST", 0, List.of()), response);
    }
}
