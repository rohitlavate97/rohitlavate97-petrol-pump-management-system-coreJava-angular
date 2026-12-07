package com.petrolpump.validation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * General-purpose rules. All except {@link #notNull()} and {@link #notBlank()} accept
 * {@code null} (see {@link Rule}). Messages complete the sentence "&lt;field&gt; ...", e.g.
 * {@code pricePerLitre must be greater than 0}.
 */
public final class Rules {

    private Rules() {
        throw new AssertionError("Utility class");
    }

    // ---------------------------------------------------------------- presence

    public static <T> Rule<T> notNull() {
        return value -> value == null ? Optional.of("must not be null") : Optional.empty();
    }

    /** Fails for {@code null}, empty and whitespace-only strings. */
    public static Rule<String> notBlank() {
        return value -> value == null || value.isBlank() ? Optional.of("must not be blank") : Optional.empty();
    }

    // ---------------------------------------------------------------- strings

    /**
     * Length in Unicode code points, not {@code char}s: an emoji is 2 chars (a surrogate pair)
     * but 1 character to the user, and to PostgreSQL's {@code VARCHAR(n)}.
     */
    public static Rule<String> length(int min, int max) {
        if (min < 0 || max < min) {
            throw new IllegalArgumentException("invalid length bounds " + min + ".." + max);
        }
        return Rule.of(value -> {
            int length = value.codePointCount(0, value.length());
            return length >= min && length <= max;
        }, "must be between " + min + " and " + max + " characters");
    }

    public static Rule<String> maxLength(int max) {
        return Rule.of(value -> value.codePointCount(0, value.length()) <= max, "must be at most " + max + " characters");
    }

    /** Whole-string match ({@link java.util.regex.Matcher#matches()}, not {@code find()}). */
    public static Rule<String> matches(Pattern pattern, String message) {
        Objects.requireNonNull(pattern, "pattern");
        return Rule.of(value -> pattern.matcher(value).matches(), message);
    }

    /** Membership in a fixed set; the message lists the allowed values in a stable order. */
    public static Rule<String> oneOf(Set<String> allowed) {
        Set<String> copy = Set.copyOf(allowed);
        return Rule.of(copy::contains, "must be one of " + new TreeSet<>(copy));
    }

    // ---------------------------------------------------------------- comparable values

    /**
     * Works for any naturally ordered type: {@code Integer}, {@code Long}, {@code BigDecimal},
     * {@code LocalDate}... {@code C extends Comparable<? super C>} also admits types that
     * inherit {@code compareTo} from a supertype.
     */
    public static <C extends Comparable<? super C>> Rule<C> min(C min) {
        Objects.requireNonNull(min, "min");
        return Rule.of(value -> value.compareTo(min) >= 0, "must be at least " + display(min));
    }

    public static <C extends Comparable<? super C>> Rule<C> max(C max) {
        Objects.requireNonNull(max, "max");
        return Rule.of(value -> value.compareTo(max) <= 0, "must be at most " + display(max));
    }

    public static <C extends Comparable<? super C>> Rule<C> between(C min, C max) {
        if (min.compareTo(max) > 0) {
            throw new IllegalArgumentException("min must not exceed max");
        }
        return Rule.of(value -> value.compareTo(min) >= 0 && value.compareTo(max) <= 0,
                "must be between " + display(min) + " and " + display(max));
    }

    // ---------------------------------------------------------------- decimals

    /** Uses {@code signum()}, so {@code 0.00} counts as zero regardless of scale. */
    public static Rule<BigDecimal> positive() {
        return Rule.of(value -> value.signum() > 0, "must be greater than 0");
    }

    public static Rule<BigDecimal> positiveOrZero() {
        return Rule.of(value -> value.signum() >= 0, "must not be negative");
    }

    /**
     * Significant decimal places: {@code 105.50} and {@code 105.5} both have 1, so trailing
     * zeros never cause a rejection. {@code stripTrailingZeros()} may give a negative scale
     * ({@code 100 -> 1E+2}), which is fine.
     */
    public static Rule<BigDecimal> maxDecimalPlaces(int places) {
        if (places < 0) {
            throw new IllegalArgumentException("places must not be negative");
        }
        return Rule.of(value -> value.stripTrailingZeros().scale() <= places,
                "must have at most " + places + " decimal place" + (places == 1 ? "" : "s"));
    }

    // ---------------------------------------------------------------- dates

    /** "Today" comes from the injected clock, so tests are independent of the real date. */
    public static Rule<LocalDate> notInFuture(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        return Rule.of(value -> !value.isAfter(LocalDate.now(clock)), "must not be in the future");
    }

    public static Rule<LocalDate> notInPast(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        return Rule.of(value -> !value.isBefore(LocalDate.now(clock)), "must not be in the past");
    }

    // ---------------------------------------------------------------- collections

    /** {@code Rule<Collection<?>>} fits any {@code List<X>} field through {@code Rule<? super F>}. */
    public static Rule<Collection<?>> notEmpty() {
        return value -> value == null || value.isEmpty() ? Optional.of("must not be empty") : Optional.empty();
    }

    public static Rule<Collection<?>> maxSize(int max) {
        return Rule.of(value -> value.size() <= max, "must contain at most " + max + " items");
    }

    private static String display(Object value) {
        return value instanceof BigDecimal decimal ? decimal.toPlainString() : String.valueOf(value);
    }
}
