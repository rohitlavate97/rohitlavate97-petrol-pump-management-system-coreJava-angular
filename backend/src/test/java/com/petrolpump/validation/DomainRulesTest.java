package com.petrolpump.validation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomainRulesTest {

    private static final Optional<String> OK = Optional.empty();

    private static BigDecimal dec(String value) {
        return new BigDecimal(value);
    }

    @Test
    @DisplayName("codes: 2-20 uppercase letters, digits or underscores")
    void codes() {
        for (String valid : new String[] {"PETROL", "HIGH_SPEED_DIESEL", "T1", "CNG"}) {
            assertEquals(OK, DomainRules.code().check(valid), valid);
        }
        for (String invalid : new String[] {"P", "petrol", "HIGH-SPEED", "PETROL ", "A".repeat(21)}) {
            assertTrue(DomainRules.code().check(invalid).isPresent(), invalid);
        }
    }

    @Test
    @DisplayName("price per litre: positive, at most 2 decimals, at most 10000")
    void pricePerLitre() {
        assertEquals(OK, DomainRules.pricePerLitre().check(dec("105.50")));
        assertEquals(OK, DomainRules.pricePerLitre().check(dec("92")));
        assertEquals(Optional.of("must be greater than 0"), DomainRules.pricePerLitre().check(dec("0")));
        assertEquals(Optional.of("must have at most 2 decimal places"), DomainRules.pricePerLitre().check(dec("105.555")));
        assertEquals(Optional.of("must be at most 10000"), DomainRules.pricePerLitre().check(dec("10000.01")));
    }

    @Test
    @DisplayName("litres: positive, at most 3 decimals")
    void litres() {
        assertEquals(OK, DomainRules.litres().check(dec("12.345")));
        assertEquals(OK, DomainRules.litres().check(dec("20000")));
        assertEquals(Optional.of("must have at most 3 decimal places"), DomainRules.litres().check(dec("12.3456")));
        assertEquals(Optional.of("must be greater than 0"), DomainRules.litres().check(dec("-5")));
    }

    @Test
    @DisplayName("amounts: positive, paise precision")
    void amounts() {
        assertEquals(OK, DomainRules.amount().check(dec("1108246.18")));
        assertEquals(Optional.of("must have at most 2 decimal places"), DomainRules.amount().check(dec("1108246.175")));
    }

    @Test
    @DisplayName("Indian mobile numbers")
    void mobile() {
        assertEquals(OK, DomainRules.indianMobile().check("9876543210"));
        assertEquals(OK, DomainRules.indianMobile().check("6000000000"));
        for (String invalid : new String[] {"5876543210", "987654321", "98765432101", "+919876543210", "98765 43210"}) {
            assertTrue(DomainRules.indianMobile().check(invalid).isPresent(), invalid);
        }
    }

    @Test
    @DisplayName("e-mail shape")
    void email() {
        assertEquals(OK, DomainRules.email().check("manager@pump.example.in"));
        assertTrue(DomainRules.email().check("manager@localhost").isPresent());
        assertTrue(DomainRules.email().check("two@@signs.com").isPresent());
        assertTrue(DomainRules.email().check("a b@c.com").isPresent());
    }

    @Test
    @DisplayName("GSTIN: published sample and synthetic numbers with computed check characters pass")
    void validGstins() {
        assertEquals(OK, DomainRules.gstin().check("27AAPFU0939F1ZV"));   // sample used in GST documentation
        for (String first14 : new String[] {"29ABCDE1234F1Z", "07PQRST9876K2Z", "33LMNOP0001A1Z"}) {
            String gstin = first14 + DomainRules.gstinCheckCharacter(first14);

            assertEquals(OK, DomainRules.gstin().check(gstin), gstin);
        }
    }

    @Test
    @DisplayName("GSTIN: wrong layout and wrong check character get different messages")
    void invalidGstins() {
        assertEquals(Optional.of("must be a 15-character GSTIN, e.g. 27AAPFU0939F1ZV"),
                DomainRules.gstin().check("27AAPFU0939F1Z"));
        assertEquals(Optional.of("must be a 15-character GSTIN, e.g. 27AAPFU0939F1ZV"),
                DomainRules.gstin().check("27aapfu0939f1zv"));
        assertEquals(Optional.of("has an invalid check character"), DomainRules.gstin().check("27AAPFU0939F1ZW"));
    }

    @Test
    @DisplayName("the check character catches every single-character typo")
    void detectsSingleCharacterTypos() {
        String valid = "27AAPFU0939F1ZV";
        String alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        for (int position = 0; position < 14; position++) {
            for (char replacement : alphabet.toCharArray()) {
                if (replacement == valid.charAt(position)) {
                    continue;
                }
                String typo = valid.substring(0, position) + replacement + valid.substring(position + 1);

                assertFalse(DomainRules.hasValidGstinCheckCharacter(typo), typo);
            }
        }
    }
}
