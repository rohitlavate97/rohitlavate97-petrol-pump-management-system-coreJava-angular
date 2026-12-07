package com.petrolpump.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PathTemplateTest {

    private static Optional<Map<String, String>> match(String template, String path) {
        return PathTemplate.of(template).match(RequestPath.segments(path));
    }

    @Test
    @DisplayName("literal template matches only the identical path")
    void literal() {
        assertEquals(Optional.of(Map.of()), match("/api/v1/health", "/api/v1/health"));
        assertTrue(match("/api/v1/health", "/api/v1/healthz").isEmpty());
        assertTrue(match("/api/v1/health", "/api/v1").isEmpty());
    }

    @Test
    @DisplayName("extracts path variables")
    void variables() {
        assertEquals(Optional.of(Map.of("dispenserId", "3", "nozzleId", "12")),
                match("/dispensers/{dispenserId}/nozzles/{nozzleId}", "/dispensers/3/nozzles/12"));
    }

    @Test
    @DisplayName("variable values are decoded")
    void decodedVariable() {
        assertEquals(Optional.of(Map.of("code", "HIGH SPEED")), match("/fuel/{code}", "/fuel/HIGH%20SPEED"));
    }

    @Test
    @DisplayName("a variable never matches an empty segment")
    void emptyVariable() {
        assertTrue(match("/fuel-tanks/{id}", "/fuel-tanks//").isEmpty());
        assertTrue(match("/a/{x}/b", "/a//b").isEmpty());
    }

    @Test
    @DisplayName("matching is case-sensitive")
    void caseSensitive() {
        assertTrue(match("/api/v1/health", "/API/v1/health").isEmpty());
    }

    @Test
    @DisplayName("root template")
    void rootTemplate() {
        assertEquals(Optional.of(Map.of()), match("/", "/"));
        assertEquals("/", PathTemplate.of("/").shape());
    }

    @Test
    @DisplayName("shape erases variable names")
    void shape() {
        assertEquals("/fuel-tanks/{}/calibration", PathTemplate.of("/fuel-tanks/{id}/calibration").shape());
        assertEquals(PathTemplate.of("/a/{id}").shape(), PathTemplate.of("/a/{name}").shape());
    }

    @Test
    @DisplayName("literal segments sort before variables at the first difference")
    void specificity() {
        List<PathTemplate> templates = new ArrayList<>(List.of(
                PathTemplate.of("/fuel-tanks/{id}"),
                PathTemplate.of("/fuel-tanks/low-stock"),
                PathTemplate.of("/{any}/low-stock")));

        Collections.sort(templates);

        assertEquals("[/fuel-tanks/low-stock, /fuel-tanks/{id}, /{any}/low-stock]", templates.toString());
        assertEquals(0, PathTemplate.of("/a/{id}").compareTo(PathTemplate.of("/a/{name}")));
    }

    @Test
    @DisplayName("malformed templates are rejected at compile time")
    void invalidTemplates() {
        assertThrows(IllegalArgumentException.class, () -> PathTemplate.of("no-slash"));
        assertThrows(IllegalArgumentException.class, () -> PathTemplate.of("/trailing/"));
        assertThrows(IllegalArgumentException.class, () -> PathTemplate.of("/a//b"));
        assertThrows(IllegalArgumentException.class, () -> PathTemplate.of("/a/{id}/b/{id}"));
        assertThrows(IllegalArgumentException.class, () -> PathTemplate.of("/a/{1id}"));
        assertThrows(IllegalArgumentException.class, () -> PathTemplate.of("/a/prefix{id}"));
        assertThrows(IllegalArgumentException.class, () -> PathTemplate.of("/a b"));
    }
}
