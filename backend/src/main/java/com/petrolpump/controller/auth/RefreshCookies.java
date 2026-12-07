package com.petrolpump.controller.auth;

import com.petrolpump.config.RefreshTokenConfig;
import com.petrolpump.server.ResponseCookie;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.service.auth.RefreshTokenService;

import java.util.Objects;

/**
 * The refresh-token cookie: {@code HttpOnly} (unreadable by JavaScript, so XSS can't steal it),
 * {@code Secure}, {@code SameSite=Strict} (not sent on cross-site requests - the CSRF defence for
 * the cookie-authenticated refresh and logout endpoints) and scoped to {@code /api/v1/auth}.
 */
public final class RefreshCookies {

    private final RefreshTokenConfig config;

    public RefreshCookies(RefreshTokenConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    public ResponseCookie issue(RefreshTokenService.IssuedRefreshToken token) {
        return new ResponseCookie(RefreshTokenConfig.COOKIE_NAME, token.value(), RefreshTokenConfig.COOKIE_PATH,
                config.ttl(), true, config.secureCookie(), ResponseCookie.SameSite.STRICT);
    }

    public ResponseCookie clear() {
        return ResponseCookie.deletion(RefreshTokenConfig.COOKIE_NAME, RefreshTokenConfig.COOKIE_PATH,
                config.secureCookie(), ResponseCookie.SameSite.STRICT);
    }

    /** The refresh token the browser sent, or {@code null}. */
    public String read(ServerRequest request) {
        return request.cookie(RefreshTokenConfig.COOKIE_NAME).orElse(null);
    }
}
