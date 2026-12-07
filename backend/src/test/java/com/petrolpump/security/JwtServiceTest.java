package com.petrolpump.security;

import com.petrolpump.config.SecurityConfig;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.TokenExpiredException;
import com.petrolpump.exception.UnauthenticatedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String SECRET = "dGVzdC1vbmx5LWp3dC1zZWNyZXQtMzItYnl0ZXMhISE=";
    private static final Instant T0 = Instant.parse("2026-11-24T04:30:00Z");
    private static final AuthenticatedUser ASHA = new AuthenticatedUser(7, "asha.k", Set.of(RoleCode.MANAGER, RoleCode.EMPLOYEE));

    /** A clock the test can move. */
    private static final class MovableClock extends Clock {
        Instant now = T0;

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static SecurityConfig config(String secret, String issuer, String audience) {
        return new SecurityConfig(4, secret, issuer, audience, Duration.ofMinutes(15), 5, Duration.ofMinutes(15));
    }

    private final MovableClock clock = new MovableClock();
    private final JwtService jwt = new JwtService(config(SECRET, "ppms", "ppms-api"), clock);

    private static String decodePart(String token, int index) {
        return new String(Base64.getUrlDecoder().decode(token.split("\\.")[index]), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("issue then verify returns the same principal; expiry is now + TTL")
    void roundTrip() {
        JwtService.IssuedToken token = jwt.issue(ASHA);

        assertEquals(ASHA, jwt.verify(token.value()));
        assertEquals(T0.plus(Duration.ofMinutes(15)), token.expiresAt());
    }

    @Test
    @DisplayName("claims are readable by anyone: identifiers and roles only")
    void claimsArePublic() {
        String claims = decodePart(jwt.issue(ASHA).value(), 1);

        assertTrue(claims.contains("\"sub\":\"7\""), claims);
        assertTrue(claims.contains("\"username\":\"asha.k\""), claims);
        assertTrue(claims.contains("\"roles\":[\"MANAGER\",\"EMPLOYEE\"]"), claims);
        assertTrue(claims.contains("\"iss\":\"ppms\""), claims);
        assertTrue(claims.contains("\"jti\":"), claims);
    }

    @Test
    @DisplayName("every token has a unique id")
    void uniqueIds() {
        assertNotEquals(decodePart(jwt.issue(ASHA).value(), 1), decodePart(jwt.issue(ASHA).value(), 1));
    }

    @Test
    @DisplayName("expired tokens are TOKEN_EXPIRED; within the clock-skew allowance they still pass")
    void expiry() {
        String token = jwt.issue(ASHA).value();

        clock.now = T0.plus(Duration.ofMinutes(15)).plusSeconds(JwtService.CLOCK_SKEW_SECONDS - 1);
        assertEquals(ASHA, jwt.verify(token));

        clock.now = T0.plus(Duration.ofMinutes(15)).plusSeconds(JwtService.CLOCK_SKEW_SECONDS + 1);
        assertThrows(TokenExpiredException.class, () -> jwt.verify(token));
    }

    @Test
    @DisplayName("a tampered payload fails the signature check")
    void tampered() {
        String[] parts = jwt.issue(ASHA).value().split("\\.");
        String forgedClaims = decodePart(String.join(".", parts), 1).replace("\"MANAGER\"", "\"SUPER_ADMIN\"");
        String forged = parts[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(forgedClaims.getBytes(StandardCharsets.UTF_8)) + "." + parts[2];

        assertThrows(UnauthenticatedException.class, () -> jwt.verify(forged));
    }

    @Test
    @DisplayName("an unsigned alg=none token is rejected")
    void algNone() {
        String claims = jwt.issue(ASHA).value().split("\\.")[1];
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));

        assertThrows(UnauthenticatedException.class, () -> jwt.verify(header + "." + claims + "."));
    }

    @Test
    @DisplayName("tokens from another key, issuer or audience are rejected")
    void foreignTokens() {
        String otherSecret = Base64.getEncoder().encodeToString("another-32-byte-secret-for-tests".getBytes(StandardCharsets.US_ASCII));

        assertThrows(UnauthenticatedException.class,
                () -> jwt.verify(new JwtService(config(otherSecret, "ppms", "ppms-api"), clock).issue(ASHA).value()));
        assertThrows(UnauthenticatedException.class,
                () -> jwt.verify(new JwtService(config(SECRET, "someone-else", "ppms-api"), clock).issue(ASHA).value()));
        assertThrows(UnauthenticatedException.class,
                () -> jwt.verify(new JwtService(config(SECRET, "ppms", "another-api"), clock).issue(ASHA).value()));
    }

    @Test
    @DisplayName("garbage and empty tokens are a plain 401")
    void garbage() {
        for (String bad : new String[] {"", "abc", "a.b.c", "not.a.jwt.at.all"}) {
            assertThrows(UnauthenticatedException.class, () -> jwt.verify(bad), bad);
        }
    }

    @Test
    @DisplayName("issued tokens never appear in toString")
    void tokenMasked() {
        JwtService.IssuedToken token = jwt.issue(ASHA);

        assertFalse(token.toString().contains(token.value()));
    }
}
