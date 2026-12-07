package com.petrolpump.validation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RulesTest {

    private static final Optional<String> OK = Optional.empty();

    /** 2026-11-16 in India. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-16T04:30:00Z"), ZoneId.of("Asia/Kolkata"));

    private static BigDecimal dec(String value) {
        return new BigDecimal(value);
    }

    @Test
    @DisplayName("notNull and notBlank are the only rules that reject null")
    void presence() {
        assertEquals(Optional.of("must not be null"), Rules.notNull().check(null));
        assertEquals(OK, Rules.notNull().check(0));
        for (String blank : new String[] {null, "", "   ", "\t\n"}) {
            assertEquals(Optional.of("must not be blank"), Rules.notBlank().check(blank));
        }
        assertEquals(OK, Rules.length(2, 5).check(null));
        assertEquals(OK, Rules.positive().check(null));
        assertEquals(OK, Rules.notInFuture(CLOCK).check(null));
    }

    @Test
    @DisplayName("length counts characters as users see them (code points)")
    void lengthInCodePoints() {
        Rule<String> rule = Rules.length(2, 5);

        assertEquals(OK, rule.check("ab"));
        assertEquals(OK, rule.check("abcde"));
        assertEquals(Optional.of("must be between 2 and 5 characters"), rule.check("a"));
        assertEquals(Optional.of("must be between 2 and 5 characters"), rule.check("abcdef"));
        assertEquals(OK, rule.check("⛽⛽"));               // BMP characters: 1 char each
        assertEquals(OK, Rules.maxLength(1).check("😀"));   // surrogate pair: 2 chars, 1 code point
        assertThrows(IllegalArgumentException.class, () -> Rules.length(5, 2));
    }

    @Test
    @DisplayName("matches requires the whole string to match")
    void wholeStringMatch() {
        Rule<String> digits = Rules.matches(Pattern.compile("\\d+"), "must contain only digits");

        assertEquals(OK, digits.check("123"));
        assertEquals(Optional.of("must contain only digits"), digits.check("12a3"));
    }

    @Test
    @DisplayName("oneOf lists allowed values in sorted order")
    void oneOf() {
        Rule<String> rule = Rules.oneOf(Set.of("UPI", "CASH", "CARD"));

        assertEquals(OK, rule.check("UPI"));
        assertEquals(Optional.of("must be one of [CARD, CASH, UPI]"), rule.check("CHEQUE"));
    }

    @Test
    @DisplayName("min/max/between work for any Comparable, with inclusive bounds")
    void comparableBounds() {
        assertEquals(OK, Rules.min(1).check(1));
        assertEquals(Optional.of("must be at least 1"), Rules.min(1).check(0));
        assertEquals(Optional.of("must be at most 10000"), Rules.max(dec("1E+4")).check(dec("10000.01")));
        assertEquals(OK, Rules.between(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)).check(LocalDate.of(2026, 6, 1)));
        assertEquals(Optional.of("must be between 2026-01-01 and 2026-12-31"),
                Rules.between(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)).check(LocalDate.of(2027, 1, 1)));
        assertThrows(IllegalArgumentException.class, () -> Rules.between(5, 1));
    }

    @Test
    @DisplayName("BigDecimal comparisons ignore scale")
    void decimalComparisonIgnoresScale() {
        assertEquals(OK, Rules.max(dec("100")).check(dec("100.000")));
        assertEquals(Optional.of("must be greater than 0"), Rules.positive().check(dec("0.000")));
        assertEquals(OK, Rules.positiveOrZero().check(dec("0.00")));
        assertEquals(Optional.of("must not be negative"), Rules.positiveOrZero().check(dec("-0.01")));
    }

    @Test
    @DisplayName("maxDecimalPlaces counts significant decimals only")
    void decimalPlaces() {
        Rule<BigDecimal> twoPlaces = Rules.maxDecimalPlaces(2);

        assertEquals(OK, twoPlaces.check(dec("105.50")));
        assertEquals(OK, twoPlaces.check(dec("105.500")));   // trailing zero is not significant
        assertEquals(OK, twoPlaces.check(dec("100")));
        assertEquals(OK, twoPlaces.check(dec("1E+3")));
        assertEquals(Optional.of("must have at most 2 decimal places"), twoPlaces.check(dec("105.505")));
        assertEquals(Optional.of("must have at most 1 decimal place"), Rules.maxDecimalPlaces(1).check(dec("0.25")));
    }

    @Test
    @DisplayName("date rules use the injected clock's 'today' in its time zone")
    void dates() {
        // 04:30 UTC on the 16th is already the 16th in India; the 17th is still the future.
        assertEquals(OK, Rules.notInFuture(CLOCK).check(LocalDate.of(2026, 11, 16)));
        assertEquals(Optional.of("must not be in the future"), Rules.notInFuture(CLOCK).check(LocalDate.of(2026, 11, 17)));
        assertEquals(OK, Rules.notInPast(CLOCK).check(LocalDate.of(2026, 11, 16)));
        assertEquals(Optional.of("must not be in the past"), Rules.notInPast(CLOCK).check(LocalDate.of(2026, 11, 15)));
    }

    @Test
    @DisplayName("collection rules apply to any collection type")
    void collections() {
        assertEquals(Optional.of("must not be empty"), Rules.notEmpty().check(List.of()));
        assertEquals(Optional.of("must not be empty"), Rules.notEmpty().check(null));
        assertEquals(OK, Rules.notEmpty().check(Set.of(1)));
        assertEquals(Optional.of("must contain at most 2 items"), Rules.maxSize(2).check(List.of(1, 2, 3)));
    }

    @Test
    @DisplayName("rules compose into domain rules")
    void composition() {
        Rule<BigDecimal> price = Rules.positive().and(Rules.maxDecimalPlaces(2)).and(Rules.max(dec("10000")));

        assertTrue(price.check(dec("105.50")).isEmpty());
        assertEquals(Optional.of("must be greater than 0"), price.check(dec("-1.234")));
        assertEquals(Optional.of("must have at most 2 decimal places"), price.check(dec("1.234")));
    }
}
