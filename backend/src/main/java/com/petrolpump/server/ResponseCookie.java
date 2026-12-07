package com.petrolpump.server;

import java.time.Duration;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A {@code Set-Cookie} header value (RFC 6265).
 *
 * <ul>
 *   <li>{@code HttpOnly}: JavaScript cannot read the cookie, so an XSS bug can't steal it.</li>
 *   <li>{@code Secure}: only sent over HTTPS.</li>
 *   <li>{@code SameSite=Strict}: not sent on requests started by other sites - the main CSRF
 *       defence for cookie-authenticated endpoints.</li>
 *   <li>{@code Path}: limits which requests carry the cookie.</li>
 * </ul>
 * Names and values are restricted to safe characters, so a value can never inject extra
 * attributes (e.g. {@code "; Domain=evil"}).
 */
public record ResponseCookie(String name, String value, String path, Duration maxAge,
                             boolean httpOnly, boolean secure, SameSite sameSite) {

    public enum SameSite { STRICT, LAX, NONE }

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]+");
    /** Cookie-value characters without quotes, separators or whitespace. */
    private static final Pattern VALUE = Pattern.compile("[A-Za-z0-9._~+/=-]*");
    private static final Pattern PATH = Pattern.compile("/[A-Za-z0-9/._-]*");

    public ResponseCookie {
        Objects.requireNonNull(maxAge, "maxAge");
        Objects.requireNonNull(sameSite, "sameSite");
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid cookie name");
        }
        if (value == null || !VALUE.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid cookie value for " + name);
        }
        if (path == null || !PATH.matcher(path).matches()) {
            throw new IllegalArgumentException("Invalid cookie path");
        }
        if (maxAge.isNegative()) {
            throw new IllegalArgumentException("maxAge must not be negative");
        }
        if (sameSite == SameSite.NONE && !secure) {
            throw new IllegalArgumentException("SameSite=None requires Secure (browsers reject it otherwise)");
        }
    }

    /** A cookie that deletes {@code name} at {@code path} in the browser (Max-Age=0, empty value). */
    public static ResponseCookie deletion(String name, String path, boolean secure, SameSite sameSite) {
        return new ResponseCookie(name, "", path, Duration.ZERO, true, secure, sameSite);
    }

    public String toHeaderValue() {
        StringBuilder header = new StringBuilder(name).append('=').append(value)
                .append("; Path=").append(path)
                .append("; Max-Age=").append(maxAge.toSeconds());
        if (httpOnly) {
            header.append("; HttpOnly");
        }
        if (secure) {
            header.append("; Secure");
        }
        header.append("; SameSite=").append(switch (sameSite) {
            case STRICT -> "Strict";
            case LAX -> "Lax";
            case NONE -> "None";
        });
        return header.toString();
    }

    /** Masks the value: cookies here carry session secrets. */
    @Override
    public String toString() {
        return "ResponseCookie[" + name + "=****; Path=" + path + "]";
    }
}
