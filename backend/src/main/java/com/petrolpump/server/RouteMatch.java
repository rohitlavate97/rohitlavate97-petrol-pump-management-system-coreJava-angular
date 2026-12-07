package com.petrolpump.server;

import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Result of resolving a request against the {@link Router}: exactly one of three outcomes,
 * modeled as a sealed interface so callers handle every case in an exhaustive switch.
 */
public sealed interface RouteMatch permits RouteMatch.Found, RouteMatch.MethodNotAllowed, RouteMatch.NotFound {

    /** A route matched the path and method. */
    record Found(Route route, Map<String, String> pathParams) implements RouteMatch {
        public Found {
            Objects.requireNonNull(route, "route");
            pathParams = Map.copyOf(pathParams);
        }
    }

    /** The path exists, but not for this method. */
    record MethodNotAllowed(Set<HttpMethod> allowed) implements RouteMatch {
        public MethodNotAllowed {
            if (allowed.isEmpty()) {
                throw new IllegalArgumentException("allowed methods must not be empty");
            }
            allowed = Set.copyOf(allowed);
        }

        /** Value for the {@code Allow} header, in a stable (enum declaration) order. */
        public String allowHeader() {
            return EnumSet.copyOf(allowed).stream().map(Enum::name).collect(Collectors.joining(", "));
        }
    }

    /** No route has this path. */
    record NotFound() implements RouteMatch {
    }
}
