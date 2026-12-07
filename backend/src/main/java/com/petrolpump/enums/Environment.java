package com.petrolpump.enums;

import com.petrolpump.util.EnumParser;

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

    /** Case-insensitive lookup that reports the accepted values on failure. */
    public static Environment fromValue(String value) {
        return EnumParser.parse(Environment.class, value);
    }

    public boolean isProduction() {
        return this == PROD;
    }
}
