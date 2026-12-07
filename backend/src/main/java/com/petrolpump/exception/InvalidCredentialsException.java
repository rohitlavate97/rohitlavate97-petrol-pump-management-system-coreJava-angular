package com.petrolpump.exception;

import java.io.Serial;

/**
 * 401 INVALID_CREDENTIALS: login failed. Deliberately one message for every cause (unknown user,
 * wrong password, locked or disabled account) so the response doesn't reveal which accounts exist
 * or which passwords were right; the real reason goes to the audit log only.
 */
public class InvalidCredentialsException extends UnauthenticatedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public InvalidCredentialsException() {
        super("INVALID_CREDENTIALS", "Invalid username or password");
    }
}
