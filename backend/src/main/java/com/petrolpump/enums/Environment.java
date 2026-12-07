package com.petrolpump.enums;

import com.petrolpump.exception.ConfigurationException;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/**
 * Runtime environment the application is deployed in.
 *
 * <p>An enum gives a closed, type-safe set of values: the compiler rejects unknown
 * environments and {@code switch} expressions over it can be checked for exhaustiveness.
 */
public enum Environment {
    DEV,
    TEST,
    PROD;

    /**
     * Case-insensitive lookup. Unlike {@link Enum#valueOf(Class, String)}, it reports
     * a configuration error listing the accepted values instead of a bare
     * {@link IllegalArgumentException}.
     */
    public static Environment fromValue(String value) {
        Objects.requireNonNull(value, "value");
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(environment -> environment.name().equals(normalized))
                .findFirst()
                .orElseThrow(() -> new ConfigurationException(
                        "Unknown environment '" + value + "'. Expected one of " + Arrays.toString(values())));
    }

    public boolean isProduction() {
        return this == PROD;
    }
}
