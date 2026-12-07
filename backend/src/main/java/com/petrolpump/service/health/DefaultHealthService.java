package com.petrolpump.service.health;

import com.petrolpump.config.ApplicationInfo;
import com.petrolpump.dto.health.HealthResponse;
import com.petrolpump.enums.HealthStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Composes {@link HealthIndicator}s: the application is UP only if every indicator is UP.
 * An indicator that throws is reported DOWN with a generic detail (the exception goes to the
 * log only), so one broken check cannot break the health endpoint itself.
 */
public final class DefaultHealthService implements HealthService {

    private static final Logger log = LoggerFactory.getLogger(DefaultHealthService.class);

    private final ApplicationInfo applicationInfo;
    private final Clock clock;
    private final Instant startedAt;
    private final List<HealthIndicator> indicators;

    public DefaultHealthService(ApplicationInfo applicationInfo, Clock clock, List<HealthIndicator> indicators) {
        this.applicationInfo = Objects.requireNonNull(applicationInfo, "applicationInfo");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.indicators = List.copyOf(indicators);
        this.startedAt = clock.instant();
    }

    @Override
    public HealthResponse health() {
        List<HealthResponse.ComponentHealth> components = new ArrayList<>(indicators.size());
        HealthStatus overall = HealthStatus.UP;
        for (HealthIndicator indicator : indicators) {
            HealthCheckResult result = safeCheck(indicator);
            if (result.status() == HealthStatus.DOWN) {
                overall = HealthStatus.DOWN;
            }
            components.add(new HealthResponse.ComponentHealth(result.name(), result.status().name(), result.detail()));
        }
        return new HealthResponse(
                overall.name(),
                applicationInfo.name(),
                applicationInfo.version(),
                applicationInfo.environment().name(),
                Duration.between(startedAt, clock.instant()).toSeconds(),
                components);
    }

    private static HealthCheckResult safeCheck(HealthIndicator indicator) {
        try {
            HealthCheckResult result = indicator.check();
            return result != null ? result : HealthCheckResult.down(indicator.name(), "No result");
        } catch (RuntimeException e) {
            log.warn("Health indicator '{}' failed", indicator.name(), e);
            return HealthCheckResult.down(indicator.name(), "Check failed; see server logs");
        }
    }
}
