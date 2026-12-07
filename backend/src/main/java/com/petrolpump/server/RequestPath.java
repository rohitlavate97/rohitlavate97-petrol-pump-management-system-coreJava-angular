package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Splits a request path into decoded segments for route matching.
 *
 * <p>Works on the <em>raw</em> path ({@code URI.getRawPath()}): splitting must happen
 * before decoding, so an encoded slash ({@code %2F}) stays inside one segment instead of
 * creating a new one. Each segment is then percent-decoded as UTF-8. Unlike query strings,
 * {@code +} in a path is a literal plus, not a space.
 *
 * <p>Trailing-slash policy: one trailing slash is ignored, so {@code /api/v1/health/}
 * matches {@code /api/v1/health}. Empty segments ({@code //}) are kept as empty strings
 * and never match a route.
 */
public final class RequestPath {

    private RequestPath() {
        throw new AssertionError("Utility class");
    }

    public static List<String> segments(String rawPath) {
        if (rawPath == null || rawPath.isEmpty() || rawPath.charAt(0) != '/') {
            throw new BadRequestException("Request path must start with '/'");
        }
        String path = rawPath.length() > 1 && rawPath.endsWith("/")
                ? rawPath.substring(0, rawPath.length() - 1)
                : rawPath;
        if (path.equals("/")) {
            return List.of();
        }
        // limit -1 keeps trailing empty strings, so "/a//b" yields ["a", "", "b"]
        String[] parts = path.substring(1).split("/", -1);
        List<String> segments = new ArrayList<>(parts.length);
        for (String part : parts) {
            segments.add(decodeSegment(part));
        }
        return List.copyOf(segments);
    }

    private static String decodeSegment(String raw) {
        try {
            // URLDecoder implements form decoding ('+' -> space); protect literal pluses.
            return URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Malformed percent-encoding in request path", e);
        }
    }
}
