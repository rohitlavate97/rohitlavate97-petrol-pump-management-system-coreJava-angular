package com.petrolpump.util;

import java.util.List;
import java.util.Objects;

/**
 * Minimal builder for flat JSON objects, used until Jackson is introduced in Phase 4A.
 *
 * <pre>{@code
 * String json = JsonWriter.object()
 *         .string("status", "UP")
 *         .number("uptimeSeconds", 42)
 *         .raw("data", nestedJson)
 *         .build();
 * }</pre>
 *
 * <p>Not thread-safe: create one per response (it is a short-lived local object).
 */
public final class JsonWriter {

    private final StringBuilder json = new StringBuilder(128).append('{');
    private boolean hasFields;

    private JsonWriter() {
    }

    public static JsonWriter object() {
        return new JsonWriter();
    }

    /** Adds a string field; {@code null} becomes JSON {@code null}. */
    public JsonWriter string(String name, String value) {
        return field(name, value == null ? "null" : quote(value));
    }

    public JsonWriter number(String name, Number value) {
        return field(name, value == null ? "null" : value.toString());
    }

    public JsonWriter bool(String name, boolean value) {
        return field(name, Boolean.toString(value));
    }

    /** Adds a value that is already valid JSON (a nested object or array). */
    public JsonWriter raw(String name, String jsonValue) {
        return field(name, jsonValue == null ? "null" : jsonValue);
    }

    public String build() {
        return json.toString() + '}';
    }

    private JsonWriter field(String name, String jsonValue) {
        Objects.requireNonNull(name, "name");
        if (hasFields) {
            json.append(',');
        }
        json.append(quote(name)).append(':').append(jsonValue);
        hasFields = true;
        return this;
    }

    /** Joins already-serialized JSON values into a JSON array, e.g. {@code [{"a":1},{"a":2}]}. */
    public static String array(List<String> jsonValues) {
        return "[" + String.join(",", jsonValues) + "]";
    }

    /**
     * Returns {@code value} as a JSON string literal, escaping quotes, backslashes and
     * control characters (RFC 8259, section 7). Unescaped user input in JSON is an
     * injection bug: a value containing {@code "} would break or rewrite the document.
     */
    public static String quote(String value) {
        Objects.requireNonNull(value, "value");
        StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
