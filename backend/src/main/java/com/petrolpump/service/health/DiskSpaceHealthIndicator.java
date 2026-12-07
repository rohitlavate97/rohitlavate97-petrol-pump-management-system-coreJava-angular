package com.petrolpump.service.health;

import java.io.File;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * DOWN when the disk holding {@code path} (e.g. the log directory) has less free space than the
 * threshold: a full disk stops logging and, later, the database.
 */
public final class DiskSpaceHealthIndicator implements HealthIndicator {

    public static final long DEFAULT_THRESHOLD_BYTES = 100L * 1024 * 1024;

    private final LongSupplier usableBytes;
    private final long thresholdBytes;

    public DiskSpaceHealthIndicator(Path path, long thresholdBytes) {
        this(() -> new File(Objects.requireNonNull(path, "path").toAbsolutePath().toString()).getUsableSpace(), thresholdBytes);
    }

    /** Visible for tests: inject the free-space reading. */
    DiskSpaceHealthIndicator(LongSupplier usableBytes, long thresholdBytes) {
        if (thresholdBytes < 0) {
            throw new IllegalArgumentException("thresholdBytes must not be negative");
        }
        this.usableBytes = Objects.requireNonNull(usableBytes, "usableBytes");
        this.thresholdBytes = thresholdBytes;
    }

    @Override
    public String name() {
        return "diskSpace";
    }

    @Override
    public HealthCheckResult check() {
        long free = usableBytes.getAsLong();
        String detail = (free / (1024 * 1024)) + " MB free";
        return free >= thresholdBytes ? HealthCheckResult.up(name(), detail) : HealthCheckResult.down(name(), detail);
    }
}
