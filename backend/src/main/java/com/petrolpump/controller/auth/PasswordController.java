package com.petrolpump.controller.auth;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.dto.auth.ChangePasswordRequest;
import com.petrolpump.dto.auth.ForgotPasswordRequest;
import com.petrolpump.dto.auth.ResetPasswordRequest;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.auth.PasswordService;
import com.petrolpump.validation.auth.PasswordRequestValidators;

import java.util.Objects;

/** Password change (authenticated) and the forgot/reset flow (public). */
public final class PasswordController implements Controller {

    public static final String CHANGE = AppConstants.API_BASE_PATH + "/auth/password/change";
    public static final String FORGOT = AppConstants.API_BASE_PATH + "/auth/password/forgot";
    public static final String RESET = AppConstants.API_BASE_PATH + "/auth/password/reset";

    /** Identical for every e-mail, registered or not. */
    static final String FORGOT_MESSAGE = "If an account exists for this e-mail address, a reset link has been sent";

    private final PasswordService passwordService;
    private final RefreshCookies cookies;

    public PasswordController(PasswordService passwordService, RefreshCookies cookies) {
        this.passwordService = Objects.requireNonNull(passwordService, "passwordService");
        this.cookies = Objects.requireNonNull(cookies, "cookies");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.post(CHANGE, this::change);
        routes.publicPost(FORGOT, this::forgot);
        routes.publicPost(RESET, this::reset);
    }

    /** 204; every session (this one included) has ended, so the cookie is cleared - log in again. */
    ServerResponse change(ServerRequest request) {
        ChangePasswordRequest body = request.bodyAs(ChangePasswordRequest.class, PasswordRequestValidators.CHANGE);
        passwordService.changePassword(Controller.principalOf(request), body, Controller.metadataOf(request));
        return ServerResponse.noContent().withCookie(cookies.clear());
    }

    /** Always 200 with the same message: the response never reveals whether the e-mail is registered. */
    ServerResponse forgot(ServerRequest request) {
        ForgotPasswordRequest body = request.bodyAs(ForgotPasswordRequest.class, PasswordRequestValidators.FORGOT);
        passwordService.requestReset(body.email(), Controller.metadataOf(request));
        return ServerResponse.ok(FORGOT_MESSAGE, null);
    }

    /** 204 after a successful reset; sessions are revoked, so the cookie is cleared. */
    ServerResponse reset(ServerRequest request) {
        ResetPasswordRequest body = request.bodyAs(ResetPasswordRequest.class, PasswordRequestValidators.RESET);
        passwordService.resetPassword(body, Controller.metadataOf(request));
        return ServerResponse.noContent().withCookie(cookies.clear());
    }
}
