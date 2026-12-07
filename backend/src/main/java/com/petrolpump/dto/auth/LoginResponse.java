package com.petrolpump.dto.auth;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.petrolpump.dto.user.UserResponse;

import java.time.Instant;

/**
 * Successful login. The client sends {@code accessToken} as {@code Authorization: Bearer ...};
 * {@code expiresIn} (seconds) tells it when to refresh (Phase 7E).
 */
@JsonPropertyOrder({"accessToken", "tokenType", "expiresIn", "expiresAt", "user"})
public record LoginResponse(String accessToken, String tokenType, long expiresIn, Instant expiresAt, UserResponse user) {

    @Override
    public String toString() {
        return "LoginResponse[accessToken=****, expiresAt=" + expiresAt + ", user=" + user.username() + "]";
    }
}
