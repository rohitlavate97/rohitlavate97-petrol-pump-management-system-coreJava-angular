package com.petrolpump.middleware;

import com.petrolpump.server.Middleware;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;

import java.util.Map;

/**
 * Adds defensive headers to every API response, including error responses.
 *
 * <table>
 *   <caption>Headers</caption>
 *   <tr><th>Header</th><th>Purpose</th></tr>
 *   <tr><td>{@code X-Content-Type-Options: nosniff}</td>
 *       <td>Browser must trust {@code Content-Type}; stops a JSON body being run as a script</td></tr>
 *   <tr><td>{@code X-Frame-Options: DENY}</td><td>Response may not be framed (clickjacking)</td></tr>
 *   <tr><td>{@code Content-Security-Policy: default-src 'none'; frame-ancestors 'none'}</td>
 *       <td>If rendered as a page anyway, it may load nothing</td></tr>
 *   <tr><td>{@code Referrer-Policy: no-referrer}</td><td>No URLs leak to other sites</td></tr>
 *   <tr><td>{@code Cache-Control: no-store}</td>
 *       <td>API data (sales, salaries) must not be stored by browsers or proxies</td></tr>
 * </table>
 *
 * Headers a handler already set are kept ({@code withHeaderIfAbsent}), so an endpoint can opt
 * into caching. {@code Strict-Transport-Security} is added by Nginx, where TLS terminates (Phase 27).
 */
public final class SecurityHeadersMiddleware implements Middleware {

    static final Map<String, String> HEADERS = Map.of(
            "X-Content-Type-Options", "nosniff",
            "X-Frame-Options", "DENY",
            "Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'",
            "Referrer-Policy", "no-referrer",
            "Cache-Control", "no-store");

    @Override
    public ServerResponse handle(ServerRequest request, Next next) throws Exception {
        ServerResponse response = next.proceed(request);
        for (Map.Entry<String, String> header : HEADERS.entrySet()) {
            response = response.withHeaderIfAbsent(header.getKey(), header.getValue());
        }
        return response;
    }
}
