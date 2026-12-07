package com.petrolpump.server;

import java.util.Optional;

/** HTTP request methods supported by the router (RFC 9110 plus PATCH, RFC 5789). */
public enum HttpMethod {
    GET,
    HEAD,
    POST,
    PUT,
    PATCH,
    DELETE,
    OPTIONS;

    /**
     * Exact, case-sensitive lookup: RFC 9110 defines method names as case-sensitive,
     * so {@code "get"} is a different (unknown) method from {@code "GET"}.
     *
     * @return the method, or empty for methods the application does not implement
     */
    public static Optional<HttpMethod> from(String value) {
        if (value == null) {
            return Optional.empty();
        }
        for (HttpMethod method : values()) {
            if (method.name().equals(value)) {
                return Optional.of(method);
            }
        }
        return Optional.empty();
    }
}
