package com.petrolpump.validation.auth;

import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Validation for registration requests. Built with the {@link PasswordPolicy} because the
 * password rules need the username and e-mail too.
 */
public final class RegisterRequestValidator {

    /** Letters, digits, '.', '_' or '-', starting with a letter; case is normalized later. */
    public static final Pattern USERNAME = Pattern.compile("[A-Za-z][A-Za-z0-9._-]{2,49}");

    private RegisterRequestValidator() {
        throw new AssertionError("Utility class");
    }

    public static Validator<RegisterRequest> create(PasswordPolicy policy) {
        return Validator.forType(RegisterRequest.class)
                .field("username", RegisterRequest::username, Rules.notBlank(),
                        Rules.matches(USERNAME, "must be 3-50 characters: letters, digits, '.', '_' or '-', starting with a letter"))
                .field("email", RegisterRequest::email, Rules.notBlank(), DomainRules.email())
                .sensitiveField("password", RegisterRequest::password, Rules.notBlank())
                // Only when a password was given: a blank one already has its own error.
                .objectRule("password", request -> passwordPolicy(policy, request))
                .field("fullName", RegisterRequest::fullName, Rules.notBlank(), Rules.length(2, 100))
                .field("phone", RegisterRequest::phone, DomainRules.indianMobile())
                .build();
    }

    private static Optional<String> passwordPolicy(PasswordPolicy policy, RegisterRequest request) {
        if (request.password() == null || request.password().isBlank()) {
            return Optional.empty();
        }
        List<String> violations = policy.check(request.password(), request.username(), request.email());
        return violations.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", violations));
    }
}
