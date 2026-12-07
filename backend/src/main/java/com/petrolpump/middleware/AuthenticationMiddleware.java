package com.petrolpump.middleware;

import com.petrolpump.exception.UnauthenticatedException;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.security.JwtService;
import com.petrolpump.server.AttributeKey;
import com.petrolpump.server.Middleware;
import com.petrolpump.server.Route;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;

import java.util.Locale;
import java.util.Objects;

/**
 * Route middleware enforcing access tokens. It runs after routing, because only then is it known
 * whether the matched route is public.
 *
 * <ul>
 *   <li>Public route: passes through untouched (no token needed, a sent one is ignored).</li>
 *   <li>Otherwise requires {@code Authorization: Bearer <token>} (the scheme is case-insensitive,
 *       RFC 7235), verifies it and stores the {@link AuthenticatedUser} as a request attribute.</li>
 *   <li>Missing or invalid: 401 UNAUTHENTICATED; expired: 401 TOKEN_EXPIRED (the client refreshes);
 *       both carry {@code WWW-Authenticate: Bearer} via the exception mapper.</li>
 * </ul>
 *
 * <p>Verification is purely cryptographic - no database lookup per request. Endpoints that must
 * reflect account changes immediately (e.g. {@code /auth/me}) re-check the account themselves.
 */
public final class AuthenticationMiddleware implements Middleware {

    /** Where the verified caller is stored; read it with {@code Controller.principalOf(request)}. */
    public static final AttributeKey<AuthenticatedUser> PRINCIPAL = AttributeKey.of("principal", AuthenticatedUser.class);

    private static final String SCHEME = "bearer ";

    private final JwtService jwtService;

    public AuthenticationMiddleware(JwtService jwtService) {
        this.jwtService = Objects.requireNonNull(jwtService, "jwtService");
    }

    @Override
    public ServerResponse handle(ServerRequest request, Next next) throws Exception {
        boolean publicRoute = request.route().map(Route::isPublic)
                .orElseThrow(() -> new IllegalStateException("AuthenticationMiddleware must run as route middleware"));
        if (!publicRoute) {
            request.setAttribute(PRINCIPAL, jwtService.verify(bearerToken(request)));
        }
        return next.proceed(request);
    }

    static String bearerToken(ServerRequest request) {
        String header = request.header("Authorization")
                .orElseThrow(() -> new UnauthenticatedException("Authentication required"));
        if (header.length() <= SCHEME.length() || !header.substring(0, SCHEME.length()).toLowerCase(Locale.ROOT).equals(SCHEME)) {
            throw new UnauthenticatedException("Authorization header must be 'Bearer <token>'");
        }
        String token = header.substring(SCHEME.length()).strip();
        if (token.isEmpty() || token.contains(" ")) {
            throw new UnauthenticatedException("Authorization header must be 'Bearer <token>'");
        }
        return token;
    }
}
