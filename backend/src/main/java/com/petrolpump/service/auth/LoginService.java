package com.petrolpump.service.auth;

import com.petrolpump.dto.auth.LoginRequest;
import com.petrolpump.dto.auth.LoginResponse;
import com.petrolpump.service.RequestMetadata;

/** Password login issuing an access token. */
public interface LoginService {

    /**
     * @throws com.petrolpump.exception.InvalidCredentialsException (401) for any failed login,
     *         with one message whatever the cause
     */
    LoginResponse login(LoginRequest request, RequestMetadata metadata);
}
