package com.petrolpump.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();

    private List<String> check(String password) {
        return policy.check(password, "asha.k", "asha.kulkarni@example.in");
    }

    @Test
    @DisplayName("long, uncommon passphrases pass - no composition rules required")
    void acceptable() {
        assertEquals(List.of(), check("tanker arrives every tuesday"));
        assertEquals(List.of(), check("पेट्रोल पंप पासवर्ड"));
    }

    @Test
    @DisplayName("length is 12..128 code points")
    void length() {
        assertEquals(List.of("must be between 12 and 128 characters"), check("short pass"));
        assertEquals(List.of("must be between 12 and 128 characters"), check("long passphrase ".repeat(9)));
        assertEquals(List.of(), check("exactly12chr"));
    }

    @Test
    @DisplayName("common passwords are rejected regardless of case")
    void common() {
        List<String> violations = check("PetrolPump123");

        assertTrue(violations.contains("is too common; choose a less predictable password"), violations.toString());
    }

    @Test
    @DisplayName("the shipped list is loaded and includes local favourites")
    void shippedList() {
        assertTrue(check("Password@123").contains("is too common; choose a less predictable password"));
        // A known limitation: the shipped list is small, so this pattern password passes.
        // Production systems check breach corpora (millions of entries, e.g. k-anonymity range queries).
        assertTrue(check("Admin@123456").isEmpty(), "not on the small shipped list");
    }

    @Test
    @DisplayName("username or e-mail local part inside the password is rejected")
    void identity() {
        assertTrue(check("my name is asha.k ok").contains("must not contain your username or e-mail address"));
        assertTrue(check("ASHA.KULKARNI-2026").contains("must not contain your username or e-mail address"));
    }

    @Test
    @DisplayName("very short identity fragments are not forbidden")
    void shortFragments() {
        assertEquals(List.of(), policy.check("tanker arrives every tuesday", "ar", "ar@example.in"));
    }

    @Test
    @DisplayName("a single repeated character is rejected")
    void repeated() {
        assertTrue(check("aaaaaaaaaaaaaaa").contains("must not be a single repeated character"));
    }

    @Test
    @DisplayName("several violations are reported together; empty is its own message")
    void several() {
        assertEquals(List.of("must be between 12 and 128 characters",
                        "is too common; choose a less predictable password",
                        "must not contain your username or e-mail address"),
                new PasswordPolicy(Set.of("asha.k")).check("asha.k", "asha.k", null));
        assertEquals(List.of("must not be empty"), check(""));
    }
}
