package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequestPathTest {

    @Test
    @DisplayName("splits into segments")
    void splits() {
        assertEquals(List.of("api", "v1", "fuel-tanks", "7"), RequestPath.segments("/api/v1/fuel-tanks/7"));
    }

    @Test
    @DisplayName("root has no segments")
    void root() {
        assertEquals(List.of(), RequestPath.segments("/"));
    }

    @Test
    @DisplayName("one trailing slash is ignored")
    void trailingSlash() {
        assertEquals(List.of("api", "v1", "health"), RequestPath.segments("/api/v1/health/"));
    }

    @Test
    @DisplayName("empty segments are preserved so they never match")
    void emptySegments() {
        assertEquals(List.of("a", "", "b"), RequestPath.segments("/a//b"));
        assertEquals(List.of("a", ""), RequestPath.segments("/a//"));
    }

    @Test
    @DisplayName("segments are decoded after splitting: %2F stays inside one segment")
    void encodedSlash() {
        assertEquals(List.of("files", "a/b"), RequestPath.segments("/files/a%2Fb"));
    }

    @Test
    @DisplayName("decodes UTF-8 and keeps '+' literal")
    void decoding() {
        assertEquals(List.of("search", "high speed", "a+b", "₹"),
                RequestPath.segments("/search/high%20speed/a+b/%E2%82%B9"));
    }

    @Test
    @DisplayName("malformed encoding or relative path is a 400")
    void malformed() {
        assertThrows(BadRequestException.class, () -> RequestPath.segments("/a/%zz"));
        assertThrows(BadRequestException.class, () -> RequestPath.segments("relative"));
        assertThrows(BadRequestException.class, () -> RequestPath.segments(""));
    }
}
