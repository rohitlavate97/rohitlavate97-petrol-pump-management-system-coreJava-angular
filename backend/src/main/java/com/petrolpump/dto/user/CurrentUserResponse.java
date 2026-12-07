package com.petrolpump.dto.user;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;

/**
 * {@code GET /auth/me}: the profile plus what the user may do, so the frontend can show or hide
 * actions. The server still checks every request - hiding a button is convenience, not security.
 */
@JsonPropertyOrder({"user", "permissions"})
public record CurrentUserResponse(UserResponse user, List<String> permissions) {

    public CurrentUserResponse {
        permissions = List.copyOf(permissions);
    }
}
