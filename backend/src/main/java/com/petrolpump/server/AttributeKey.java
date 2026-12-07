package com.petrolpump.server;

import java.util.Objects;

/**
 * Type-safe key for per-request attributes ("typesafe heterogeneous container",
 * Effective Java item 33).
 *
 * <pre>{@code
 * static final AttributeKey<String> REQUEST_ID = AttributeKey.of("requestId", String.class);
 * request.setAttribute(REQUEST_ID, "abc");
 * Optional<String> id = request.attribute(REQUEST_ID);   // no cast at the call site
 * }</pre>
 *
 * <p>Keys compare by identity of their name and type, so create each key once as a constant.
 *
 * @param <T> type of the attribute value
 */
public record AttributeKey<T>(String name, Class<T> type) {

    public AttributeKey {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
    }

    public static <T> AttributeKey<T> of(String name, Class<T> type) {
        return new AttributeKey<>(name, type);
    }
}
