package com.petrolpump.service.auth;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.dto.auth.LoginResponse;
import com.petrolpump.entity.User;
import com.petrolpump.mapper.UserMapper;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.service.RequestMetadata;

import java.util.Objects;

/**
 * Sessions: an access token (15 min, stateless) plus a refresh token (7 days, stored, rotated).
 * One place issues both, for login and refresh alike.
 */
public final class SessionService {

    private final RefreshTokenService refreshTokens;
    private final JwtService jwtService;
    private final SecurityConfig securityConfig;

    public SessionService(RefreshTokenService refreshTokens, JwtService jwtService, SecurityConfig securityConfig) {
        this.refreshTokens = Objects.requireNonNull(refreshTokens, "refreshTokens");
        this.jwtService = Objects.requireNonNull(jwtService, "jwtService");
        this.securityConfig = Objects.requireNonNull(securityConfig, "securityConfig");
    }

    /** A new session for a user who has just proved their identity. */
    public AuthSession start(User user, RequestMetadata metadata) {
        return new AuthSession(body(user), refreshTokens.issue(user.id(), metadata));
    }

    /**
     * New access token and rotated refresh token.
     *
     * @throws com.petrolpump.exception.UnauthenticatedException if the refresh token is not usable
     */
    public AuthSession refresh(String refreshToken, RequestMetadata metadata) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(refreshToken, metadata);
        return new AuthSession(body(rotation.user()), rotation.refreshToken());
    }

    /** Ends the session; idempotent. */
    public void logout(String refreshToken, RequestMetadata metadata) {
        refreshTokens.logout(refreshToken, metadata);
    }

    private LoginResponse body(User user) {
        JwtService.IssuedToken access = jwtService.issue(new AuthenticatedUser(user.id(), user.username(), user.roles()));
        return new LoginResponse(access.value(), "Bearer", securityConfig.accessTokenTtl().toSeconds(), access.expiresAt(),
                UserMapper.toResponse(user));
    }
}
