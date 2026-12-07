package com.petrolpump.dto.auth;

/** Body of {@code POST /api/v1/auth/password/forgot}. */
public record ForgotPasswordRequest(String email) {
}
