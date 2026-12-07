package com.petrolpump.config;

import com.petrolpump.enums.Environment;
import com.petrolpump.exception.ConfigurationException;

import java.util.Objects;

/**
 * Identity of the running application.
 *
 * <p>A record is a transparent, immutable data carrier: the compiler generates the
 * constructor, accessors, {@code equals}, {@code hashCode} and {@code toString}.
 * Validation lives in the compact constructor so an invalid instance can never exist.
 */
public record ApplicationInfo(String name, String version, Environment environment) {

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
}
