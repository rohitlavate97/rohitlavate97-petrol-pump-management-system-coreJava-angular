package com.petrolpump.dto.auth;

/**
 * Body of {@code POST /api/v1/auth/login}.
 *
 * @param identifier username or e-mail address (an '@' means e-mail)
 */
public record LoginRequest(String identifier, String password) {

    @Override
    public String toString() {
        return "LoginRequest[identifier=" + identifier + ", password=****]";
    }
}
