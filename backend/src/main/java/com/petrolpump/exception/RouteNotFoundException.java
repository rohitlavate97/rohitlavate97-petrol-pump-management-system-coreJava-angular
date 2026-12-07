package com.petrolpump.exception;

import java.io.Serial;

/** 404: no endpoint is registered for the request path. */
public class RouteNotFoundException extends ApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    public RouteNotFoundException(String method, String path) {
        super(404, "ROUTE_NOT_FOUND", "No endpoint for " + method + " " + path);
    }
}
