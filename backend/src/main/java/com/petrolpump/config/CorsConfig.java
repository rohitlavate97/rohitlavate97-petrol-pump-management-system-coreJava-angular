package com.petrolpump.config;

import com.petrolpump.exception.ConfigurationException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cross-Origin Resource Sharing policy.
 *
 * @param allowedOrigins   exact origins allowed to call the API from a browser
 * @param allowedMethods   methods allowed in cross-origin requests
 * @param allowedHeaders   request headers a browser may send cross-origin
 * @param exposedHeaders   response headers browser JavaScript may read
 * @param allowCredentials whether browsers may send cookies (needed for the refresh-token cookie)
 * @param maxAgeSeconds    how long a browser may cache a preflight response
 */
public record CorsConfig(Set<String> allowedOrigins,
                         List<String> allowedMethods,
                         List<String> allowedHeaders,
                         List<String> exposedHeaders,
                         boolean allowCredentials,
                         long maxAgeSeconds) {

    public static final List<String> DEFAULT_METHODS = List.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
    public static final List<String> DEFAULT_ALLOWED_HEADERS =
            List.of("Authorization", "Content-Type", "X-Request-Id", "Idempotency-Key");
    public static final List<String> DEFAULT_EXPOSED_HEADERS = List.of("X-Request-Id", "Location");

    public CorsConfig {
        allowedOrigins = Set.copyOf(allowedOrigins);
        allowedMethods = List.copyOf(allowedMethods);
        allowedHeaders = List.copyOf(allowedHeaders);
        exposedHeaders = List.copyOf(exposedHeaders);
        if (allowCredentials && allowedOrigins.contains("*")) {
            // Browsers refuse this combination, and reflecting any origin with credentials
            // would let every website act as the logged-in user.
            throw new ConfigurationException("cors.allowed-origins must not contain '*' when cors.allow-credentials=true");
        }
        allowedOrigins.stream().filter(origin -> !origin.equals("*")).forEach(CorsConfig::validateOrigin);
        if (maxAgeSeconds < 0) {
            throw new ConfigurationException("cors.max-age-seconds must not be negative");
        }
    }

    public static CorsConfig from(ApplicationProperties properties) {
        return new CorsConfig(
                Set.copyOf(properties.getList("cors.allowed-origins", List.of())),
                DEFAULT_METHODS,
                DEFAULT_ALLOWED_HEADERS,
                DEFAULT_EXPOSED_HEADERS,
                properties.getBoolean("cors.allow-credentials", true),
                properties.getLong("cors.max-age-seconds", 3600));
    }

    /** Exact, case-sensitive match as sent in the {@code Origin} header. */
    public boolean isOriginAllowed(String origin) {
        return allowedOrigins.contains(origin) || allowedOrigins.contains("*");
    }

    public boolean isMethodAllowed(String method) {
        return allowedMethods.contains(method);
    }

    /** Header names are case-insensitive; compares in lower case. */
    public boolean areHeadersAllowed(List<String> requestedHeaders) {
        Set<String> allowed = allowedHeaders.stream().map(h -> h.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        return requestedHeaders.stream().allMatch(h -> allowed.contains(h.toLowerCase(Locale.ROOT)));
    }

    /** An origin is {@code scheme://host[:port]} with no path, query or trailing slash. */
    private static void validateOrigin(String origin) {
        try {
            URI uri = new URI(origin);
            boolean valid = ("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                    && uri.getHost() != null
                    && (uri.getRawPath() == null || uri.getRawPath().isEmpty())
                    && uri.getRawQuery() == null && uri.getRawFragment() == null && uri.getUserInfo() == null;
            if (!valid) {
                throw new ConfigurationException("Invalid CORS origin '" + origin + "'; expected scheme://host[:port]");
            }
        } catch (URISyntaxException e) {
            throw new ConfigurationException("Invalid CORS origin '" + origin + "'", e);
        }
    }
}
