package com.petrolpump.validation.auth;

import com.petrolpump.dto.auth.LoginRequest;
import com.petrolpump.validation.FieldError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginRequestValidatorTest {

    @Test
    @DisplayName("shape checks only: no password policy at login; password never echoed")
    void shape() {
        assertTrue(LoginRequestValidator.VALIDATOR.validate(new LoginRequest("asha.k", "old-short")).isValid());

        List<FieldError> errors = LoginRequestValidator.VALIDATOR.validate(new LoginRequest(" ", "x".repeat(1025))).errors();

        assertEquals(List.of("identifier", "password"), errors.stream().map(FieldError::field).toList());
        assertEquals(null, errors.get(1).rejectedValue());
        assertFalse(new LoginRequest("asha.k", "secret").toString().contains("secret"));
    }
}
