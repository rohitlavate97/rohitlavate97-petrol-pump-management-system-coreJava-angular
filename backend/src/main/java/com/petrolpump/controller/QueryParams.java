package com.petrolpump.controller;

import com.petrolpump.exception.BadRequestException;
import com.petrolpump.server.ServerRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Typed, strict query parameters for list endpoints. A malformed value is a client mistake and
 * answers 400 naming the parameter - never silently "no filter".
 */
public final class QueryParams {

    public static final int MAX_TERM_LENGTH = 100;

    private QueryParams() {
        throw new AssertionError("Utility class");
    }

    /** Case-insensitive enum; unknown values list the allowed ones. */
    public static <E extends Enum<E>> E enumParam(ServerRequest request, String name, Class<E> type) {
        return request.queryParams().first(name).map(value -> {
            String normalized = value.strip().toUpperCase(Locale.ROOT);
            for (E constant : type.getEnumConstants()) {
                if (constant.name().equals(normalized)) {
                    return constant;
                }
            }
            throw new BadRequestException("Query parameter '" + name + "' must be one of " + Arrays.toString(type.getEnumConstants()));
        }).orElse(null);
    }

    /** Only "true" or "false", any case. */
    public static Boolean booleanParam(ServerRequest request, String name) {
        return request.queryParams().first(name).map(value -> switch (value.strip().toLowerCase(Locale.ROOT)) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> throw new BadRequestException("Query parameter '" + name + "' must be true or false");
        }).orElse(null);
    }

    /** A positive id such as {@code fuelCategoryId}. */
    public static Long idParam(ServerRequest request, String name) {
        return request.queryParams().first(name).map(value -> {
            try {
                long id = Long.parseLong(value.strip());
                if (id > 0) {
                    return id;
                }
            } catch (NumberFormatException e) {
                // fall through to the 400 below
            }
            throw new BadRequestException("Query parameter '" + name + "' must be a positive number");
        }).orElse(null);
    }

    /** A required decimal such as {@code dipMm}; missing or malformed values are a 400. */
    public static BigDecimal requiredDecimalParam(ServerRequest request, String name) {
        String value = request.queryParams().first(name)
                .orElseThrow(() -> new BadRequestException("Query parameter '" + name + "' is required"));
        try {
            return new BigDecimal(value.strip());
        } catch (NumberFormatException e) {
            throw new BadRequestException("Query parameter '" + name + "' must be a decimal number");
        }
    }

    /** A bounded count such as {@code limit}; {@code defaultValue} when absent. */
    public static int intParam(ServerRequest request, String name, int defaultValue, int min, int max) {
        return request.queryParams().first(name).map(value -> {
            try {
                int parsed = Integer.parseInt(value.strip());
                if (parsed >= min && parsed <= max) {
                    return parsed;
                }
            } catch (NumberFormatException e) {
                // fall through to the 400 below
            }
            throw new BadRequestException("Query parameter '" + name + "' must be a whole number from " + min + " to " + max);
        }).orElse(defaultValue);
    }

    /** An ISO calendar date such as {@code 2026-11-30}. */
    public static LocalDate dateParam(ServerRequest request, String name) {
        return request.queryParams().first(name).map(value -> {
            try {
                return LocalDate.parse(value.strip());
            } catch (DateTimeParseException e) {
                throw new BadRequestException("Query parameter '" + name + "' must be a date like 2026-11-30");
            }
        }).orElse(null);
    }

    /** A free-text search term, at most {@value #MAX_TERM_LENGTH} characters. */
    public static String termParam(ServerRequest request, String name) {
        Optional<String> term = request.queryParams().first(name);
        if (term.isPresent() && term.get().length() > MAX_TERM_LENGTH) {
            throw new BadRequestException("Query parameter '" + name + "' must be at most " + MAX_TERM_LENGTH + " characters");
        }
        return term.orElse(null);
    }
}
