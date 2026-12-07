package com.petrolpump.controller.auth;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.auth.AuthSession;
import com.petrolpump.service.auth.SessionService;

import java.util.Objects;

/**
 * Cookie-authenticated session endpoints. Public routes: the refresh cookie is the credential, and
 * logout must work even when the access token has already expired.
 */
public final class SessionController implements Controller {

    public static final String REFRESH = AppConstants.API_BASE_PATH + "/auth/refresh";
    public static final String LOGOUT = AppConstants.API_BASE_PATH + "/auth/logout";

    private final SessionService sessionService;
    private final RefreshCookies cookies;

    public SessionController(SessionService sessionService, RefreshCookies cookies) {
        this.sessionService = Objects.requireNonNull(sessionService, "sessionService");
        this.cookies = Objects.requireNonNull(cookies, "cookies");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.publicPost(REFRESH, this::refresh);
        routes.publicPost(LOGOUT, this::logout);
    }

    /** {@code POST /api/v1/auth/refresh}: 200 with a new access token and a rotated cookie, or 401. */
    ServerResponse refresh(ServerRequest request) {
        AuthSession session = sessionService.refresh(cookies.read(request), Controller.metadataOf(request));
        return ServerResponse.ok("Session refreshed", session.body())
                .withHeader("Cache-Control", "no-store")
                .withCookie(cookies.issue(session.refreshToken()));
    }

    /** {@code POST /api/v1/auth/logout}: always 204, revokes the session if any, clears the cookie. */
    ServerResponse logout(ServerRequest request) {
        sessionService.logout(cookies.read(request), Controller.metadataOf(request));
        return ServerResponse.noContent().withCookie(cookies.clear());
    }
}
