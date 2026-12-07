package com.petrolpump.constants;

/**
 * Application-wide constants shared across layers.
 *
 * <p>A constants holder is {@code final} and has a private constructor so it can never be
 * instantiated or subclassed. Prefer an {@code enum} when the values form a closed set.
 */
public final class AppConstants {

    /** Version prefix for every REST endpoint, e.g. {@code /api/v1/fuel-categories}. */
    public static final String API_BASE_PATH = "/api/v1";

    /** Content type used for all JSON responses. */
    public static final String CONTENT_TYPE_JSON = "application/json; charset=UTF-8";

    /** Maximum accepted request body size (1 MiB); larger bodies get 413. */
    public static final int MAX_REQUEST_BODY_BYTES = 1_048_576;

    private AppConstants() {
        throw new AssertionError("AppConstants is a constants holder and must not be instantiated");
    }
}
