package com.petrolpump.server;

import com.petrolpump.enums.Permission;

import java.util.Objects;

/**
 * One registered endpoint: method + path template + handler + who may call it.
 *
 * @param permission required in addition to authentication, or {@code null} when any authenticated
 *                   user may call the route; public routes never require one
 */
public record Route(HttpMethod method, PathTemplate template, RequestHandler handler, RouteAccess access,
                    Permission permission) {

    public Route {
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(handler, "handler");
        Objects.requireNonNull(access, "access");
        if (permission != null && access == RouteAccess.PUBLIC) {
            throw new IllegalArgumentException("A public route cannot require a permission: " + method + " " + template);
        }
    }

    public Route(HttpMethod method, PathTemplate template, RequestHandler handler, RouteAccess access) {
        this(method, template, handler, access, null);
    }

    /** An authenticated route - the secure default. */
    public Route(HttpMethod method, PathTemplate template, RequestHandler handler) {
        this(method, template, handler, RouteAccess.AUTHENTICATED, null);
    }

    public boolean isPublic() {
        return access == RouteAccess.PUBLIC;
    }

    @Override
    public String toString() {
        return method + " " + template + (isPublic() ? " (public)" : "") + (permission != null ? " [" + permission + "]" : "");
    }
}
