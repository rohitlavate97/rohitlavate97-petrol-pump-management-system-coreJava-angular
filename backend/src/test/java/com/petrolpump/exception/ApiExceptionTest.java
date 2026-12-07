package com.petrolpump.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiExceptionTest {

    @Test
    @DisplayName("subclasses fix status and error code")
    void subclasses() {
        BadRequestException badRequest = new BadRequestException("bad");
        PayloadTooLargeException tooLarge = new PayloadTooLargeException(1024);

        assertEquals(400, badRequest.status());
        assertEquals("BAD_REQUEST", badRequest.errorCode());
        assertEquals(413, tooLarge.status());
        assertEquals("PAYLOAD_TOO_LARGE", tooLarge.errorCode());
        assertTrue(tooLarge.getMessage().contains("1024"));
    }

    @Test
    @DisplayName("keeps the cause for logging")
    void keepsCause() {
        IllegalArgumentException cause = new IllegalArgumentException("x");

        assertSame(cause, new BadRequestException("bad", cause).getCause());
    }

    @Test
    @DisplayName("only error statuses are allowed")
    void rejectsNonErrorStatus() {
        assertThrows(IllegalArgumentException.class, () -> new ApiException(200, "OK", "not an error"));
    }

    @Test
    @DisplayName("is unchecked so it can cross lambda and interface boundaries")
    void isUnchecked() {
        assertTrue(RuntimeException.class.isAssignableFrom(ApiException.class));
    }
}
