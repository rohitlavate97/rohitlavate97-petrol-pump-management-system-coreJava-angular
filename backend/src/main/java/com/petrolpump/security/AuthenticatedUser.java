package com.petrolpump.security;

import com.petrolpump.enums.RoleCode;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * The caller behind a verified access token: what handlers and authorization (Phase 8) need,
 * without a database lookup per request.
 */
public record AuthenticatedUser(long userId, String username, Set<RoleCode> roles) {

    public AuthenticatedUser {
        Objects.requireNonNull(username, "username");
        roles = roles.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(roles));
    }

    public boolean hasRole(RoleCode role) {
        return roles.contains(role);
    }
}
