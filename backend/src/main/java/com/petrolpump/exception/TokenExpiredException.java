package com.petrolpump.exception;

import java.io.Serial;

/** 401 with code TOKEN_EXPIRED: tells the client to refresh its access token and retry. */
public class TokenExpiredException extends UnauthenticatedException {

    @Serial
    private static final long serialVersionUID = 1L;

    public TokenExpiredException() {
        super("TOKEN_EXPIRED", "Access token has expired");
    }
}
