package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Identity of the running application.
 *
 * <p>A record is a transparent, immutable data carrier: the compiler generates the
 * constructor, accessors, {@code equals}, {@code hashCode} and {@code toString}.
 * Validation lives in the compact constructor so an invalid instance can never exist.
 */
public record ApplicationInfo(String name, String version, Environment environment) {

    /** The station's local time zone unless {@code app.time-zone} says otherwise. */
    public static final String DEFAULT_TIME_ZONE = "Asia/Kolkata";

    public ApplicationInfo {
        if (name == null || name.isBlank()) {
            throw new ConfigurationException("app.name must not be blank");
        }
        if (version == null || version.isBlank()) {
            throw new ConfigurationException("app.version must not be blank");
        }
        Objects.requireNonNull(environment, "environment");
    }

    public static ApplicationInfo from(ApplicationProperties properties) {
        return new ApplicationInfo(
                properties.getRequired("app.name"),
                properties.getRequired("app.version"),
                Environment.fromValue(properties.getString("app.environment", "dev")));
    }

    /**
     * The business time zone ({@code app.time-zone}): where "a day" starts and ends for date filters
     * and reports. Instants are stored in UTC; this zone only interprets calendar dates.
     *
     * @throws ConfigurationException for an unknown zone id
     */
    public static ZoneId timeZone(ApplicationProperties properties) {
        String value = properties.getString("app.time-zone", DEFAULT_TIME_ZONE).strip();
        try {
            return ZoneId.of(value);
        } catch (DateTimeException e) {
            throw new ConfigurationException("app.time-zone must be a time zone id such as " + DEFAULT_TIME_ZONE
                    + ", got '" + value + "'");
        }
    }
}
