package com.petrolpump.service.auth;

import com.petrolpump.dto.auth.LoginResponse;

/**
 * The outcome of a login or refresh: the JSON body (access token + profile) and the refresh token,
 * which the controller puts in an HttpOnly cookie - it never appears in a response body.
 */
public record AuthSession(LoginResponse body, RefreshTokenService.IssuedRefreshToken refreshToken) {
}
