package com.petrolpump.server;

import java.util.Objects;

/** One registered endpoint: method + path template + handler + who may call it. */
public record Route(HttpMethod method, PathTemplate template, RequestHandler handler, RouteAccess access) {

    public Route {
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(handler, "handler");
        Objects.requireNonNull(access, "access");
    }

    /** An authenticated route - the secure default. */
    public Route(HttpMethod method, PathTemplate template, RequestHandler handler) {
        this(method, template, handler, RouteAccess.AUTHENTICATED);
    }

    public boolean isPublic() {
        return access == RouteAccess.PUBLIC;
    }

    @Override
    public String toString() {
        return method + " " + template + (isPublic() ? " (public)" : "");
    }
}
