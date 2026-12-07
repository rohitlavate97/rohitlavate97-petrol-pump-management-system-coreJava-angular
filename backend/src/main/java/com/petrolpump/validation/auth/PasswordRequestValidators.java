package com.petrolpump.validation.auth;

import com.petrolpump.dto.auth.ChangePasswordRequest;
import com.petrolpump.dto.auth.ForgotPasswordRequest;
import com.petrolpump.dto.auth.ResetPasswordRequest;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

/**
 * Shape checks for the password endpoints. The password policy needs the account (username,
 * e-mail), so the service applies it; length caps here bound the work a request can cause.
 */
public final class PasswordRequestValidators {

    public static final Validator<ChangePasswordRequest> CHANGE = Validator.forType(ChangePasswordRequest.class)
            .sensitiveField("currentPassword", ChangePasswordRequest::currentPassword, Rules.notBlank(), Rules.maxLength(1024))
            .sensitiveField("newPassword", ChangePasswordRequest::newPassword, Rules.notBlank(), Rules.maxLength(1024))
            .build();

    public static final Validator<ForgotPasswordRequest> FORGOT = Validator.forType(ForgotPasswordRequest.class)
            .field("email", ForgotPasswordRequest::email, Rules.notBlank(), DomainRules.email())
            .build();

    public static final Validator<ResetPasswordRequest> RESET = Validator.forType(ResetPasswordRequest.class)
            .sensitiveField("token", ResetPasswordRequest::token, Rules.notBlank(), Rules.maxLength(100))
            .sensitiveField("newPassword", ResetPasswordRequest::newPassword, Rules.notBlank(), Rules.maxLength(1024))
            .build();

    private PasswordRequestValidators() {
        throw new AssertionError("Utility class");
    }
}
