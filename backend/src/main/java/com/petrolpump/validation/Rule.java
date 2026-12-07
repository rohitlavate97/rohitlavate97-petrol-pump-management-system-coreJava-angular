package com.petrolpump.validation;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * One validation rule for a value of type {@code T}.
 *
 * <p>A functional interface returning the violation message, or empty when the value is
 * valid. Rules are small and composable:
 *
 * <pre>{@code
 * Rule<BigDecimal> price = Rules.positive().and(Rules.maxDecimalPlaces(2));
 * }</pre>
 *
 * <p><b>Null convention</b> (same as Bean Validation): every rule except {@link Rules#notNull()}
 * and {@link Rules#notBlank()} treats {@code null} as valid. "Is it present?" and "is it
 * well-formed?" are separate questions, so optional fields simply omit the presence rule.
 *
 * @param <T> type of value checked
 */
@FunctionalInterface
public interface Rule<T> {

    /** @return the violation message, or empty if {@code value} satisfies the rule */
    Optional<String> check(T value);

    /**
     * Builds a null-tolerant rule from a predicate.
     *
     * @param valid   returns true for valid (non-null) values
     * @param message message used when the predicate fails
     */
    static <T> Rule<T> of(Predicate<? super T> valid, String message) {
        Objects.requireNonNull(valid, "valid");
        Objects.requireNonNull(message, "message");
        return value -> value == null || valid.test(value) ? Optional.empty() : Optional.of(message);
    }

    /**
     * This rule, then {@code next} - short-circuiting: {@code next} is only evaluated when this
     * rule passes, so a user sees one message per field ("must be greater than 0"), not a pile
     * of consequences.
     *
     * <p>{@code Rule<? super T>}: a rule for a supertype (e.g. {@code Rule<Object>}) can check
     * a {@code T} too - a rule is a <em>consumer</em> of values.
     */
    default Rule<T> and(Rule<? super T> next) {
        Objects.requireNonNull(next, "next");
        return value -> {
            Optional<String> violation = check(value);
            return violation.isPresent() ? violation : next.check(value);
        };
    }

    /** Same check, different message (e.g. a friendlier domain wording). */
    default Rule<T> withMessage(String message) {
        Objects.requireNonNull(message, "message");
        return value -> check(value).map(ignored -> message);
    }
}
