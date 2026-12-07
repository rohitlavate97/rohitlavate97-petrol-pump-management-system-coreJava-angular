package com.petrolpump.dto.user;

/** Body of {@code PATCH /api/v1/users/{id}/status}: ACTIVE, LOCKED or DISABLED. */
public record ChangeStatusRequest(String status) {
}
