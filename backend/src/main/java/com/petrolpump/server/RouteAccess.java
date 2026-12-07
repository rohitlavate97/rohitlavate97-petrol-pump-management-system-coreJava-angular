package com.petrolpump.server;

/**
 * Who may call a route. Phase 8 adds per-route permissions on top of {@link #AUTHENTICATED}.
 */
public enum RouteAccess {
    /** Anyone, without a token: health, register, login. */
    PUBLIC,
    /** A valid access token is required. The default: forgetting to mark a route fails closed. */
    AUTHENTICATED
}
