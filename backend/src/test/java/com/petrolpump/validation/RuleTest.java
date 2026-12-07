package com.petrolpump.validation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RuleTest {

    private final Rule<Integer> even = Rule.of(n -> n % 2 == 0, "must be even");
    private final Rule<Integer> small = Rule.of(n -> n < 10, "must be less than 10");

    @Test
    @DisplayName("of() passes valid values and null, fails with the message otherwise")
    void ofPredicate() {
        assertEquals(Optional.empty(), even.check(4));
        assertEquals(Optional.empty(), even.check(null));
        assertEquals(Optional.of("must be even"), even.check(3));
    }

    @Test
    @DisplayName("and() reports the first failing rule only")
    void andShortCircuits() {
        Rule<Integer> both = even.and(small);

        assertEquals(Optional.empty(), both.check(8));
        assertEquals(Optional.of("must be even"), both.check(13));
        assertEquals(Optional.of("must be less than 10"), both.check(12));
    }

    @Test
    @DisplayName("and() does not evaluate the second rule when the first fails")
    void andIsLazy() {
        AtomicInteger calls = new AtomicInteger();
        Rule<Integer> counting = value -> {
            calls.incrementAndGet();
            return Optional.empty();
        };

        even.and(counting).check(3);

        assertEquals(0, calls.get());
    }

    @Test
    @DisplayName("and() accepts a rule written for a supertype")
    void contravariantAnd() {
        Rule<Object> notNull = value -> value == null ? Optional.of("must not be null") : Optional.empty();
        Rule<Integer> combined = Rule.<Integer>of(n -> true, "x").and(notNull);

        assertEquals(Optional.of("must not be null"), combined.check(null));
    }

    @Test
    @DisplayName("withMessage() replaces only the message")
    void withMessage() {
        Rule<Integer> friendly = even.withMessage("pumps are numbered in pairs");

        assertEquals(Optional.of("pumps are numbered in pairs"), friendly.check(3));
        assertEquals(Optional.empty(), friendly.check(2));
    }
}
