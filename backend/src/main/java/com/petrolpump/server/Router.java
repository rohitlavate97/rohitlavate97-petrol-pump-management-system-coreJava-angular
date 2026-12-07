package com.petrolpump.server;

import com.petrolpump.enums.Permission;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Maps {@code (method, path)} to a {@link Route}. Immutable once built, so it is shared by
 * all request threads without synchronization.
 *
 * <h2>Resolution rules</h2>
 * <ol>
 *   <li>Only routes with the same number of segments as the path are considered (they are
 *       pre-grouped by segment count, so lookup does not scan every route).</li>
 *   <li>Candidates are tried from most to least specific ({@link PathTemplate#compareTo}):
 *       the first one whose template matches <em>and</em> whose method equals the request
 *       method wins.</li>
 *   <li>{@code HEAD} falls back to the matching {@code GET} route (the writer omits the body).</li>
 *   <li>If templates match but no method does: {@code 405} with every allowed method
 *       ({@code HEAD} added wherever {@code GET} exists).</li>
 *   <li>Otherwise {@code 404}.</li>
 * </ol>
 *
 * <p>A linear scan per segment count is plenty for a few hundred routes. A trie keyed by
 * segment would scale further; it is not worth the complexity here.
 */
public final class Router {

    private static final RouteMatch.NotFound NOT_FOUND = new RouteMatch.NotFound();

    private final List<Route> routes;
    private final Map<Integer, List<Route>> routesBySegmentCount;

    private Router(List<Route> routes) {
        this.routes = List.copyOf(routes);
        Map<Integer, List<Route>> grouped = new HashMap<>();
        for (Route route : routes) {
            grouped.computeIfAbsent(route.template().segmentCount(), count -> new ArrayList<>()).add(route);
        }
        // List.sort is stable: routes with equally specific templates keep registration order.
        Map<Integer, List<Route>> sorted = new HashMap<>();
        grouped.forEach((count, list) -> {
            list.sort(Comparator.comparing(Route::template));
            sorted.put(count, List.copyOf(list));
        });
        this.routesBySegmentCount = Collections.unmodifiableMap(sorted);
    }

    public static Builder builder() {
        return new Builder();
    }

    public RouteMatch resolve(HttpMethod method, List<String> pathSegments) {
        List<Route> candidates = routesBySegmentCount.getOrDefault(pathSegments.size(), List.of());
        Set<HttpMethod> allowed = EnumSet.noneOf(HttpMethod.class);
        RouteMatch.Found headFallback = null;

        for (Route route : candidates) {
            Optional<Map<String, String>> params = route.template().match(pathSegments);
            if (params.isEmpty()) {
                continue;
            }
            if (route.method() == method) {
                return new RouteMatch.Found(route, params.get());
            }
            allowed.add(route.method());
            if (method == HttpMethod.HEAD && route.method() == HttpMethod.GET && headFallback == null) {
                headFallback = new RouteMatch.Found(route, params.get());
            }
        }

        if (headFallback != null) {
            return headFallback;
        }
        if (allowed.isEmpty()) {
            return NOT_FOUND;
        }
        if (allowed.contains(HttpMethod.GET)) {
            allowed.add(HttpMethod.HEAD);
        }
        return new RouteMatch.MethodNotAllowed(allowed);
    }

    /** All routes in registration order (for startup logging and diagnostics). */
    public List<Route> routes() {
        return routes;
    }

    /**
     * Collects routes and validates them; {@link #build()} returns an immutable router.
     * Not thread-safe - use it on the startup thread only.
     */
    public static final class Builder {

        private final List<Route> routes = new ArrayList<>();
        private final Map<String, Route> byMethodAndShape = new HashMap<>();

        private Builder() {
        }

        /** A route anyone may call without a token. Every other method registers an authenticated route. */
        public Builder publicGet(String template, RequestHandler handler) {
            return route(HttpMethod.GET, template, handler, RouteAccess.PUBLIC);
        }

        public Builder publicPost(String template, RequestHandler handler) {
            return route(HttpMethod.POST, template, handler, RouteAccess.PUBLIC);
        }

        public Builder get(String template, RequestHandler handler) {
            return route(HttpMethod.GET, template, handler);
        }

        public Builder post(String template, RequestHandler handler) {
            return route(HttpMethod.POST, template, handler);
        }

        public Builder put(String template, RequestHandler handler) {
            return route(HttpMethod.PUT, template, handler);
        }

        public Builder patch(String template, RequestHandler handler) {
            return route(HttpMethod.PATCH, template, handler);
        }

        public Builder delete(String template, RequestHandler handler) {
            return route(HttpMethod.DELETE, template, handler);
        }

        /**
         * Registers an <em>authenticated</em> route (the secure default).
         *
         * @throws IllegalArgumentException if the template is malformed
         * @throws IllegalStateException    if a route with the same method and shape exists
         *                                  ({@code /a/{id}} and {@code /a/{name}} conflict)
         */
        public Builder route(HttpMethod method, String template, RequestHandler handler) {
            return route(method, template, handler, RouteAccess.AUTHENTICATED);
        }

        /**
         * Registers a route with explicit access.
         *
         * @throws IllegalArgumentException if the template is malformed
         * @throws IllegalStateException    if a route with the same method and shape exists
         */
        public Builder route(HttpMethod method, String template, RequestHandler handler, RouteAccess access) {
            return add(new Route(method, PathTemplate.of(template), handler, access));
        }

        /**
         * Registers an authenticated route that also requires {@code permission}; callers without it
         * get 403 from the authorization middleware.
         */
        public Builder route(HttpMethod method, String template, Permission permission, RequestHandler handler) {
            Objects.requireNonNull(permission, "permission");
            return add(new Route(method, PathTemplate.of(template), handler, RouteAccess.AUTHENTICATED, permission));
        }

        public Builder get(String template, Permission permission, RequestHandler handler) {
            return route(HttpMethod.GET, template, permission, handler);
        }

        public Builder post(String template, Permission permission, RequestHandler handler) {
            return route(HttpMethod.POST, template, permission, handler);
        }

        public Builder put(String template, Permission permission, RequestHandler handler) {
            return route(HttpMethod.PUT, template, permission, handler);
        }

        public Builder patch(String template, Permission permission, RequestHandler handler) {
            return route(HttpMethod.PATCH, template, permission, handler);
        }

        public Builder delete(String template, Permission permission, RequestHandler handler) {
            return route(HttpMethod.DELETE, template, permission, handler);
        }

        private Builder add(Route route) {
            String key = route.method() + " " + route.template().shape();
            Route existing = byMethodAndShape.putIfAbsent(key, route);
            if (existing != null) {
                throw new IllegalStateException("Route " + route + " conflicts with already registered " + existing);
            }
            routes.add(route);
            return this;
        }

        public Router build() {
            return new Router(routes);
        }
    }
}
