package com.petrolpump.controller.auth;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.dto.auth.LoginRequest;
import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.dto.user.CurrentUserResponse;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.auth.AuthSession;
import com.petrolpump.service.auth.LoginService;
import com.petrolpump.service.auth.RegistrationService;
import com.petrolpump.service.user.UserProfileService;
import com.petrolpump.validation.Validator;
import com.petrolpump.validation.auth.LoginRequestValidator;

import java.util.Objects;

/**
 * Authentication endpoints: registration (7B) and login (7C) are public; {@code /auth/me} (7D)
 * requires a token. Session refresh and logout: {@link SessionController} (7E).
 */
public final class AuthController implements Controller {

    public static final String REGISTER = AppConstants.API_BASE_PATH + "/auth/register";
    public static final String LOGIN = AppConstants.API_BASE_PATH + "/auth/login";
    public static final String ME = AppConstants.API_BASE_PATH + "/auth/me";
    static final String USERS = AppConstants.API_BASE_PATH + "/users/";

    private final RegistrationService registrationService;
    private final Validator<RegisterRequest> registerValidator;
    private final LoginService loginService;
    private final UserProfileService userProfileService;
    private final RefreshCookies refreshCookies;

    public AuthController(RegistrationService registrationService, Validator<RegisterRequest> registerValidator,
                          LoginService loginService, UserProfileService userProfileService, RefreshCookies refreshCookies) {
        this.registrationService = Objects.requireNonNull(registrationService, "registrationService");
        this.registerValidator = Objects.requireNonNull(registerValidator, "registerValidator");
        this.loginService = Objects.requireNonNull(loginService, "loginService");
        this.userProfileService = Objects.requireNonNull(userProfileService, "userProfileService");
        this.refreshCookies = Objects.requireNonNull(refreshCookies, "refreshCookies");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.publicPost(REGISTER, this::register);
        routes.publicPost(LOGIN, this::login);
        routes.get(ME, this::me);
    }

    /** {@code GET /api/v1/auth/me}: the caller's current profile (authenticated). */
    ServerResponse me(ServerRequest request) {
        CurrentUserResponse current = userProfileService.currentUser(Controller.principalOf(request));
        return ServerResponse.ok("Current user", current).withHeader("Cache-Control", "no-store");
    }

    /**
     * {@code POST /api/v1/auth/login}: 200 with the access token and profile, plus the refresh
     * token as an HttpOnly cookie; 401 INVALID_CREDENTIALS for every failure; 422 for a malformed body.
     */
    ServerResponse login(ServerRequest request) {
        LoginRequest body = request.bodyAs(LoginRequest.class, LoginRequestValidator.VALIDATOR);
        AuthSession session = loginService.login(body, Controller.metadataOf(request));
        // Tokens must not be stored by browsers or proxies (SecurityHeadersMiddleware sets no-store too).
        return ServerResponse.ok("Login successful", session.body())
                .withHeader("Cache-Control", "no-store")
                .withCookie(refreshCookies.issue(session.refreshToken()));
    }

    /**
     * {@code POST /api/v1/auth/register}: 400 malformed JSON, 422 invalid fields (all at once),
     * 409 taken username/e-mail, 201 with {@code Location} and the public profile.
     */
    ServerResponse register(ServerRequest request) {
        RegisterRequest body = request.bodyAs(RegisterRequest.class, registerValidator);
        UserResponse user = registrationService.register(body, Controller.metadataOf(request));
        return ServerResponse.created("Registration successful", user, USERS + user.id());
    }
}
