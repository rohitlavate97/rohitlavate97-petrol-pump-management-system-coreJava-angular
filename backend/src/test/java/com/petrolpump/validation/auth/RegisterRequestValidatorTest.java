package com.petrolpump.validation.auth;

import com.petrolpump.dto.auth.RegisterRequest;
import com.petrolpump.security.PasswordPolicy;
import com.petrolpump.validation.FieldError;
import com.petrolpump.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegisterRequestValidatorTest {

    private static final String GOOD_PASSWORD = "tanker arrives every tuesday";

    private final Validator<RegisterRequest> validator = RegisterRequestValidator.create(new PasswordPolicy());

    private List<FieldError> errors(RegisterRequest request) {
        return validator.validate(request).errors();
    }

    private static FieldError error(List<FieldError> errors, String field) {
        return errors.stream().filter(e -> e.field().equals(field)).findFirst().orElseThrow(() -> new AssertionError(field + " missing"));
    }

    @Test
    @DisplayName("a complete, valid request passes; phone is optional")
    void valid() {
        assertTrue(errors(new RegisterRequest("Asha.K", "asha@example.in", GOOD_PASSWORD, "Asha Kulkarni", "9876543210")).isEmpty());
        assertTrue(errors(new RegisterRequest("asha_k", "asha@example.in", GOOD_PASSWORD, "Asha Kulkarni", null)).isEmpty());
    }

    @Test
    @DisplayName("every invalid field is reported in one pass")
    void allErrors() {
        List<FieldError> errors = errors(new RegisterRequest("1asha", "not-an-email", "short", "A", "12345"));

        assertEquals(List.of("username", "email", "password", "fullName", "phone"), errors.stream().map(FieldError::field).toList());
    }

    @Test
    @DisplayName("password policy violations are joined into one message and the password is never echoed")
    void passwordPolicy() {
        FieldError password = error(errors(new RegisterRequest("asha", "asha@example.in", "asha123", "Asha", null)), "password");

        assertEquals("must be between 12 and 128 characters; must not contain your username or e-mail address", password.message());
        assertNull(password.rejectedValue());
    }

    @Test
    @DisplayName("a blank password gets exactly one error")
    void blankPassword() {
        List<FieldError> errors = errors(new RegisterRequest("asha", "asha@example.in", " ", "Asha", null));

        assertEquals(List.of(new FieldError("password", "must not be blank", null)), errors);
    }

    @Test
    @DisplayName("the request's toString never includes the password")
    void toStringMasksPassword() {
        assertFalse(new RegisterRequest("asha", "a@b.in", GOOD_PASSWORD, "Asha", null).toString().contains(GOOD_PASSWORD));
    }
}
