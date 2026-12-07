package com.petrolpump.util;

import com.petrolpump.exception.ConfigurationException;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

/**
 * Case-insensitive, whitespace-tolerant parsing of configuration values into enums.
 *
 * <p>The bounded type parameter {@code E extends Enum<E>} restricts callers to real enum
 * types, so {@code type.getEnumConstants()} is guaranteed to return the constants.
 */
public final class EnumParser {

    private EnumParser() {
        throw new AssertionError("Utility class");
    }

    public static <E extends Enum<E>> E parse(Class<E> type, String value) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(value, "value");
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        E[] constants = type.getEnumConstants();
        for (E constant : constants) {
            if (constant.name().equals(normalized)) {
                return constant;
            }
        }
        throw new ConfigurationException("Unknown " + type.getSimpleName() + " '" + value
                + "'. Expected one of " + Arrays.toString(constants));
    }
}
