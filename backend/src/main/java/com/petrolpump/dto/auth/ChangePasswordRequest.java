package com.petrolpump.dto.auth;

/** Body of {@code POST /api/v1/auth/password/change}. */
public record ChangePasswordRequest(String currentPassword, String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[currentPassword=****, newPassword=****]";
    }
}
