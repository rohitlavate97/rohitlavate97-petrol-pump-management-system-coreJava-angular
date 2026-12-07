package com.petrolpump.controller.auth;

import com.petrolpump.constants.AppConstants;
import com.petrolpump.controller.Controller;
import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.dto.user.UserResponse;
import com.petrolpump.server.Router;
import com.petrolpump.server.ServerRequest;
import com.petrolpump.server.ServerResponse;
import com.petrolpump.service.auth.RegistrationService;
import com.petrolpump.validation.Validator;

import java.util.Objects;

/**
 * Public authentication endpoints. Phase 7B: registration. Login, refresh and logout follow in
 * 7C-7D.
 */
public final class AuthController implements Controller {

    public static final String REGISTER = AppConstants.API_BASE_PATH + "/auth/register";
    static final String USERS = AppConstants.API_BASE_PATH + "/users/";

    private final RegistrationService registrationService;
    private final Validator<RegisterRequest> registerValidator;

    public AuthController(RegistrationService registrationService, Validator<RegisterRequest> registerValidator) {
        this.registrationService = Objects.requireNonNull(registrationService, "registrationService");
        this.registerValidator = Objects.requireNonNull(registerValidator, "registerValidator");
    }

    @Override
    public void registerRoutes(Router.Builder routes) {
        routes.post(REGISTER, this::register);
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
