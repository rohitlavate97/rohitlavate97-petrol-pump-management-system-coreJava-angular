package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable, decoded view of a request's query string.
 *
 * <pre>{@code ?page=0&sort=name,asc&sort=code,desc&q=diesel%20premium}</pre>
 * gives {@code first("page") = "0"}, {@code all("sort") = [name,asc, code,desc]} and
 * {@code first("q") = "diesel premium"}.
 *
 * <p>Rules: names and values are percent-decoded as UTF-8 ({@code +} means space, as in
 * HTML forms); a name without {@code =} has the value {@code ""}; empty pairs are
 * ignored; insertion order is preserved; more than {@value #MAX_PARAMETERS} pairs is
 * rejected to bound the work an attacker can force per request.
 */
public final class QueryParameters {

    public static final int MAX_PARAMETERS = 100;

    private static final QueryParameters EMPTY = new QueryParameters(Map.of());

    private final Map<String, List<String>> values;

    private QueryParameters(Map<String, List<String>> values) {
        this.values = values;
    }

    public static QueryParameters empty() {
        return EMPTY;
    }

    /**
     * Parses a <em>raw</em> (still percent-encoded) query string, e.g. from
     * {@code URI.getRawQuery()}. Decoding must happen after splitting on {@code &} and
     * {@code =}, otherwise an encoded {@code %26} inside a value would split it.
     *
     * @throws BadRequestException on malformed percent-encoding or too many parameters
     */
    public static QueryParameters parse(String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return EMPTY;
        }
        Map<String, List<String>> parsed = new LinkedHashMap<>();
        int count = 0;
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            if (++count > MAX_PARAMETERS) {
                throw new BadRequestException("Too many query parameters (maximum " + MAX_PARAMETERS + ")");
            }
            int separator = pair.indexOf('=');
            String name = decode(separator < 0 ? pair : pair.substring(0, separator));
            String value = separator < 0 ? "" : decode(pair.substring(separator + 1));
            if (!name.isEmpty()) {
                parsed.computeIfAbsent(name, key -> new ArrayList<>()).add(value);
            }
        }

        // Freeze: unmodifiable map of unmodifiable lists, safe to share.
        Map<String, List<String>> frozen = new LinkedHashMap<>();
        parsed.forEach((name, list) -> frozen.put(name, List.copyOf(list)));
        return new QueryParameters(Collections.unmodifiableMap(frozen));
    }

    public Optional<String> first(String name) {
        List<String> list = values.get(name);
        return list == null ? Optional.empty() : Optional.of(list.get(0));
    }

    public List<String> all(String name) {
        return values.getOrDefault(name, List.of());
    }

    /**
     * Integer value of the first occurrence, or {@code defaultValue} when absent or blank.
     *
     * @throws BadRequestException if present but not an integer
     */
    public int intValue(String name, int defaultValue) {
        Optional<String> value = first(name).filter(v -> !v.isBlank());
        if (value.isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.get().strip());
        } catch (NumberFormatException e) {
            throw new BadRequestException("Query parameter '" + name + "' must be an integer", e);
        }
    }

    public boolean contains(String name) {
        return values.containsKey(name);
    }

    public Set<String> names() {
        return values.keySet();
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    @Override
    public String toString() {
        return values.toString();
    }

    private static String decode(String raw) {
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Malformed percent-encoding in query string", e);
        }
    }
}
