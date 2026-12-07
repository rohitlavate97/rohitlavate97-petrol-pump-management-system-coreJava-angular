package com.petrolpump.server;

import java.util.Objects;

/** One registered endpoint: method + path template + handler. */
public record Route(HttpMethod method, PathTemplate template, RequestHandler handler) {

    public Route {
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(handler, "handler");
    }

    @Override
    public String toString() {
        return method + " " + template;
    }
}
