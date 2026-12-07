package com.petrolpump.dto.auth;

/**
 * Body of {@code POST /api/v1/auth/register}. Wrapper types (no primitives) so a missing field
 * is reported by validation instead of silently becoming a default.
 *
 * @param phone optional Indian mobile number
 */
public record RegisterRequest(String username, String email, String password, String fullName, String phone) {

    /** Never print the password: records include every component in toString by default. */
    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", email=" + email + ", password=****, fullName=" + fullName + "]";
    }
}
