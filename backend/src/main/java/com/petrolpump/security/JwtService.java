package com.petrolpump.security;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.TokenExpiredException;
import com.petrolpump.exception.UnauthenticatedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Issues and verifies access tokens: JWTs signed with HMAC-SHA256.
 *
 * <p>A JWT is {@code base64url(header).base64url(claims).base64url(signature)}. The claims are
 * readable by anyone (Base64 is not encryption) - so tokens hold identifiers and roles, never
 * secrets or personal data beyond the username. The signature proves the server issued them and
 * nobody changed them.
 *
 * <p>Verification checks the signature, expiry (with {@value #CLOCK_SKEW_SECONDS} s of tolerance
 * for clock differences), issuer and audience. JJWT's {@code parseSignedClaims} only accepts
 * signed tokens, so the classic {@code "alg": "none"} downgrade is rejected.
 *
 * <p>Thread-safe: the key and the configured parser are immutable.
 */
public final class JwtService {

    static final long CLOCK_SKEW_SECONDS = 30;
    static final String CLAIM_USERNAME = "username";
    static final String CLAIM_ROLES = "roles";

    /** A signed token and when it stops being accepted. */
    public record IssuedToken(String value, Instant expiresAt) {

        /** Masks the token: a bearer credential must never reach a log line. */
        @Override
        public String toString() {
            return "IssuedToken[value=****, expiresAt=" + expiresAt + "]";
        }
    }

    private final SecretKey key;
    private final String issuer;
    private final String audience;
    private final Duration ttl;
    private final Clock clock;
    private final JwtParser parser;

    public JwtService(SecurityConfig config, Clock clock) {
        Objects.requireNonNull(config, "config");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.key = Keys.hmacShaKeyFor(config.jwtSecret());
        this.issuer = config.jwtIssuer();
        this.audience = config.jwtAudience();
        this.ttl = config.accessTokenTtl();
        this.parser = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .requireAudience(audience)
                .clockSkewSeconds(CLOCK_SKEW_SECONDS)
                // Our injected Clock drives expiry checks, so tests can move time.
                .clock(() -> Date.from(clock.instant()))
                .build();
    }

    public IssuedToken issue(AuthenticatedUser user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        String token = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .audience().add(audience).and()
                .subject(Long.toString(user.userId()))
                .claim(CLAIM_USERNAME, user.username())
                .claim(CLAIM_ROLES, user.roles().stream().sorted().map(Enum::name).toList())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new IssuedToken(token, expiresAt);
    }

    /**
     * @throws TokenExpiredException    (401 TOKEN_EXPIRED) for an expired but otherwise valid token
     * @throws UnauthenticatedException (401) for anything else: bad signature, wrong issuer or
     *                                  audience, malformed, missing claims
     */
    public AuthenticatedUser verify(String token) {
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();
            long userId = Long.parseLong(claims.getSubject());
            String username = claims.get(CLAIM_USERNAME, String.class);
            List<?> roleNames = claims.get(CLAIM_ROLES, List.class);
            if (username == null || roleNames == null) {
                throw new UnauthenticatedException("Invalid access token");
            }
            EnumSet<RoleCode> roles = EnumSet.noneOf(RoleCode.class);
            for (Object role : roleNames) {
                roles.add(RoleCode.valueOf(String.valueOf(role)));
            }
            return new AuthenticatedUser(userId, username, roles);
        } catch (ExpiredJwtException e) {
            throw new TokenExpiredException();
        } catch (JwtException | IllegalArgumentException e) {
            // IllegalArgumentException covers empty tokens, non-numeric subjects and unknown roles.
            throw new UnauthenticatedException("Invalid access token");
        }
    }
}
