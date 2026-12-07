package com.petrolpump.service.health;

import com.petrolpump.enums.HealthStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DiskSpaceHealthIndicatorTest {

    private static final long MB = 1024 * 1024;

    @Test
    @DisplayName("UP at or above the threshold, DOWN below, with free space in the detail")
    void threshold() {
        assertEquals(HealthCheckResult.up("diskSpace", "100 MB free"),
                new DiskSpaceHealthIndicator(() -> 100 * MB, 100 * MB).check());
        assertEquals(HealthCheckResult.down("diskSpace", "99 MB free"),
                new DiskSpaceHealthIndicator(() -> 99 * MB, 100 * MB).check());
    }

    @Test
    @DisplayName("reads the real disk for a path")
    void realDisk() {
        HealthCheckResult result = new DiskSpaceHealthIndicator(Path.of("."), 0).check();

        assertEquals(HealthStatus.UP, result.status());
    }

    @Test
    @DisplayName("negative threshold is rejected")
    void negativeThreshold() {
        assertThrows(IllegalArgumentException.class, () -> new DiskSpaceHealthIndicator(() -> 0, -1));
    }
}
