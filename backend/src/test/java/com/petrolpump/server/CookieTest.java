package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CookieTest {

    private static ServerRequest withCookies(String header) {
        return new ServerRequest(new FakeHttpExchange("POST", "/api/v1/auth/refresh").withRequestHeader("Cookie", header), 10);
    }

    @Test
    @DisplayName("reads a named cookie among several, trimming spaces and quotes")
    void readCookie() {
        ServerRequest request = withCookies("theme=dark; ppms_refresh=abc_DEF-123;  other=\"quoted\"");

        assertEquals(Optional.of("abc_DEF-123"), request.cookie("ppms_refresh"));
        assertEquals(Optional.of("quoted"), request.cookie("other"));
        assertEquals(Optional.empty(), request.cookie("missing"));
        assertEquals(Optional.empty(), new ServerRequest(new FakeHttpExchange("GET", "/"), 10).cookie("ppms_refresh"));
    }

    @Test
    @DisplayName("a name must match exactly, not as a suffix or prefix")
    void exactName() {
        assertEquals(Optional.empty(), withCookies("xppms_refresh=evil").cookie("ppms_refresh"));
        assertEquals(Optional.empty(), withCookies("ppms_refresh_old=evil").cookie("ppms_refresh"));
    }

    @Test
    @DisplayName("Set-Cookie carries every protective attribute")
    void setCookie() {
        ResponseCookie cookie = new ResponseCookie("ppms_refresh", "abc_DEF-123", "/api/v1/auth", Duration.ofDays(7),
                true, true, ResponseCookie.SameSite.STRICT);

        assertEquals("ppms_refresh=abc_DEF-123; Path=/api/v1/auth; Max-Age=604800; HttpOnly; Secure; SameSite=Strict",
                cookie.toHeaderValue());
        assertEquals(cookie.toHeaderValue(), ServerResponse.noContent().withCookie(cookie).headers().get("Set-Cookie"));
        assertFalse(cookie.toString().contains("abc_DEF-123"));
    }

    @Test
    @DisplayName("deletion cookies expire immediately with an empty value")
    void deletion() {
        assertEquals("ppms_refresh=; Path=/api/v1/auth; Max-Age=0; HttpOnly; SameSite=Strict",
                ResponseCookie.deletion("ppms_refresh", "/api/v1/auth", false, ResponseCookie.SameSite.STRICT).toHeaderValue());
    }

    @Test
    @DisplayName("values that could inject attributes are rejected; SameSite=None needs Secure")
    void injection() {
        assertThrows(IllegalArgumentException.class, () -> new ResponseCookie("a", "x; Domain=evil.example", "/",
                Duration.ZERO, true, true, ResponseCookie.SameSite.STRICT));
        assertThrows(IllegalArgumentException.class, () -> new ResponseCookie("a b", "x", "/",
                Duration.ZERO, true, true, ResponseCookie.SameSite.STRICT));
        assertThrows(IllegalArgumentException.class, () -> new ResponseCookie("a", "x", "/;", Duration.ZERO, true, true,
                ResponseCookie.SameSite.STRICT));
        assertThrows(IllegalArgumentException.class, () -> new ResponseCookie("a", "x", "/", Duration.ZERO, true, false,
                ResponseCookie.SameSite.NONE));
    }
}
