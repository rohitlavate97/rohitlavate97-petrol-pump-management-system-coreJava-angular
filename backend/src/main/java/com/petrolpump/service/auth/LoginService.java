package com.petrolpump.service.auth;

import com.petrolpump.dto.auth.LoginRequest;
import com.petrolpump.service.RequestMetadata;

/** Password login starting a session (access token + refresh token). */
public interface LoginService {

    /**
     * @throws com.petrolpump.exception.InvalidCredentialsException (401) for any failed login,
     *         with one message whatever the cause
     */
    AuthSession login(LoginRequest request, RequestMetadata metadata);
}
