package com.petrolpump.dto.auth;

/** Body of {@code POST /api/v1/auth/password/reset}: the token from the link and the new password. */
public record ResetPasswordRequest(String token, String newPassword) {

    @Override
    public String toString() {
        return "ResetPasswordRequest[token=****, newPassword=****]";
    }
}
