package com.petrolpump.validation.auth;

import com.petrolpump.dto.auth.LoginRequest;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

/**
 * Shape checks only - no password policy at login (old passwords must keep working). The length
 * caps bound the work a request can cause.
 */
public final class LoginRequestValidator {

    public static final Validator<LoginRequest> VALIDATOR = Validator.forType(LoginRequest.class)
            .field("identifier", LoginRequest::identifier, Rules.notBlank(), Rules.maxLength(254))
            .sensitiveField("password", LoginRequest::password, Rules.notBlank(), Rules.maxLength(1024))
            .build();

    private LoginRequestValidator() {
        throw new AssertionError("Utility class");
    }
}
