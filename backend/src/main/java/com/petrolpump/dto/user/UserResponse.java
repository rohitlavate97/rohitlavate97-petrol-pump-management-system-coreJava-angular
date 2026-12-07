package com.petrolpump.dto.user;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.time.Instant;
import java.util.List;

/** Public view of an account: everything a client may see - never the password hash. */
@JsonPropertyOrder({"id", "username", "email", "fullName", "phone", "status", "roles", "createdAt"})
public record UserResponse(long id, String username, String email, String fullName, String phone, String status,
                           List<String> roles, Instant createdAt) {

    public UserResponse {
        roles = List.copyOf(roles);
    }
}
