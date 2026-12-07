package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpMethodTest {

    @Test
    @DisplayName("recognizes standard methods")
    void recognizes() {
        assertEquals(Optional.of(HttpMethod.PATCH), HttpMethod.from("PATCH"));
        assertEquals(Optional.of(HttpMethod.GET), HttpMethod.from("GET"));
    }

    @Test
    @DisplayName("is case-sensitive and rejects unknown methods")
    void caseSensitiveAndUnknown() {
        assertTrue(HttpMethod.from("get").isEmpty());
        assertTrue(HttpMethod.from("TRACE").isEmpty());
        assertTrue(HttpMethod.from(null).isEmpty());
    }
}
