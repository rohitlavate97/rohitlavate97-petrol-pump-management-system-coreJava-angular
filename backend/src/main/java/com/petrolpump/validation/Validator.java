package com.petrolpump.validation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Validates an object of type {@code T}, collecting <em>all</em> field errors in one pass so a
 * client can fix a whole form at once instead of one field per round trip.
 *
 * <pre>{@code
 * static final Validator<CreateFuelCategoryRequest> VALIDATOR = Validator.forType(CreateFuelCategoryRequest.class)
 *         .field("name", CreateFuelCategoryRequest::name, Rules.notBlank(), Rules.length(2, 50))
 *         .field("code", CreateFuelCategoryRequest::code, Rules.notBlank(), DomainRules.code())
 *         .field("pricePerLitre", CreateFuelCategoryRequest::pricePerLitre, Rules.notNull(), DomainRules.pricePerLitre())
 *         .build();
 * }</pre>
 *
 * <p>Per field, rules run in order and stop at the first failure (one message per field).
 * Immutable once built: create validators once (as constants) and share them across threads.
 *
 * @param <T> type of the validated object
 */
public final class Validator<T> {

    /** One unit of validation work, appending errors under a path prefix. */
    @FunctionalInterface
    interface Check<T> {
        void apply(T target, String prefix, List<FieldError> errors);
    }

    private final List<Check<T>> checks;

    private Validator(List<Check<T>> checks) {
        this.checks = List.copyOf(checks);
    }

    /**
     * Starts a builder. Passing the class lets the compiler infer {@code T}, avoiding the
     * awkward {@code Validator.<CreateFuelCategoryRequest>builder()} type witness.
     */
    public static <T> Builder<T> forType(Class<T> type) {
        Objects.requireNonNull(type, "type");
        return new Builder<>();
    }

    public ValidationResult validate(T target) {
        Objects.requireNonNull(target, "target");
        List<FieldError> errors = new ArrayList<>();
        validateInto(target, "", errors);
        return errors.isEmpty() ? ValidationResult.valid() : new ValidationResult(errors);
    }

    /**
     * Validates and returns the same object, so it can be used inline:
     * {@code var command = VALIDATOR.validateOrThrow(request.bodyAs(X.class));}
     *
     * @throws com.petrolpump.exception.ValidationException (422) with every field error
     */
    public T validateOrThrow(T target) {
        validate(target).throwIfInvalid();
        return target;
    }

    void validateInto(T target, String prefix, List<FieldError> errors) {
        for (Check<T> check : checks) {
            check.apply(target, prefix, errors);
        }
    }

    static String path(String prefix, String name) {
        return prefix.isEmpty() ? name : prefix + "." + name;
    }

    /** Not thread-safe: build on one thread, then share the immutable {@link Validator}. */
    public static final class Builder<T> {

        private final List<Check<T>> checks = new ArrayList<>();

        private Builder() {
        }

        /**
         * Validates one field with rules applied in order, stopping at the first failure.
         *
         * <p>{@code @SafeVarargs}: a generic varargs parameter ({@code Rule<? super F>...})
         * is really an array of a non-reifiable type, which the compiler flags as possible
         * heap pollution. The method only reads the array, never stores into it or exposes it,
         * so the annotation is a true promise. It is allowed only on methods that cannot be
         * overridden, hence {@code final}.
         *
         * @param name   field name as it appears in JSON
         * @param getter accessor, usually a record method reference
         * @param rules  rules for the field's value
         */
        @SafeVarargs
        public final <F> Builder<T> field(String name, Function<? super T, ? extends F> getter, Rule<? super F>... rules) {
            // Copied element by element right here: handing the array itself to any other
            // method (even List.of) lets it escape, and -Xlint:varargs flags that as unsafe.
            List<Rule<? super F>> list = new ArrayList<>(rules.length);
            for (Rule<? super F> rule : rules) {
                list.add(rule);
            }
            return addField(name, getter, list, false);
        }

        /**
         * Like {@link #field}, but the rejected value is never copied into the error, for
         * passwords, tokens and similar secrets: error responses are logged and shown in UIs.
         */
        @SafeVarargs
        public final <F> Builder<T> sensitiveField(String name, Function<? super T, ? extends F> getter, Rule<? super F>... rules) {
            List<Rule<? super F>> list = new ArrayList<>(rules.length);
            for (Rule<? super F> rule : rules) {
                list.add(rule);
            }
            return addField(name, getter, list, true);
        }

        /**
         * A rule spanning several fields, reported under {@code field}; e.g. "endDate must not
         * be before startDate". The predicate sees the whole object and should treat missing
         * values as valid (presence is checked by the individual fields).
         */
        public Builder<T> check(String field, Predicate<? super T> valid, String message) {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(valid, "valid");
            Objects.requireNonNull(message, "message");
            checks.add((target, prefix, errors) -> {
                if (!valid.test(target)) {
                    errors.add(new FieldError(path(prefix, field), message, null));
                }
            });
            return this;
        }

        /**
         * A rule over the whole object, reported under {@code field} - for checks needing several
         * fields (e.g. "password must not contain the username"). The rejected value is never
         * echoed: such rules usually involve secrets. A rule returning a message is a violation.
         */
        public Builder<T> objectRule(String field, Rule<? super T> rule) {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(rule, "rule");
            checks.add((target, prefix, errors) -> rule.check(target)
                    .ifPresent(message -> errors.add(new FieldError(path(prefix, field), message, null))));
            return this;
        }

        /**
         * Validates a nested object with its own validator; error paths become
         * {@code customer.phone}. A {@code null} nested object is skipped (add a
         * {@code field(name, getter, Rules.notNull())} if it is required).
         *
         * <p>{@code Validator<? super N>}: a validator written for a supertype also fits.
         */
        public <N> Builder<T> nested(String name, Function<? super T, ? extends N> getter, Validator<? super N> validator) {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(getter, "getter");
            Objects.requireNonNull(validator, "validator");
            checks.add((target, prefix, errors) -> {
                N value = getter.apply(target);
                if (value != null) {
                    validator.validateInto(value, path(prefix, name), errors);
                }
            });
            return this;
        }

        /**
         * Validates every element of a collection; paths become {@code items[0].quantityLitres}.
         * A {@code null} element is reported as {@code items[2]: must not be null}; a {@code null}
         * collection is skipped (use {@code Rules.notEmpty()} on the field to require it).
         */
        public <E> Builder<T> each(String name, Function<? super T, ? extends Collection<? extends E>> getter,
                                   Validator<? super E> validator) {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(getter, "getter");
            Objects.requireNonNull(validator, "validator");
            checks.add((target, prefix, errors) -> {
                Collection<? extends E> values = getter.apply(target);
                if (values == null) {
                    return;
                }
                int index = 0;
                for (E element : values) {
                    String elementPath = path(prefix, name) + "[" + index++ + "]";
                    if (element == null) {
                        errors.add(new FieldError(elementPath, "must not be null", null));
                    } else {
                        validator.validateInto(element, elementPath, errors);
                    }
                }
            });
            return this;
        }

        public Validator<T> build() {
            return new Validator<>(checks);
        }

        private <F> Builder<T> addField(String name, Function<? super T, ? extends F> getter,
                                        List<Rule<? super F>> rules, boolean sensitive) {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(getter, "getter");
            if (rules.isEmpty()) {
                throw new IllegalArgumentException("Field '" + name + "' needs at least one rule");
            }
            rules.forEach(rule -> Objects.requireNonNull(rule, "rule"));
            List<Rule<? super F>> frozen = List.copyOf(rules);
            checks.add((target, prefix, errors) -> {
                F value = getter.apply(target);
                for (Rule<? super F> rule : frozen) {
                    var violation = rule.check(value);
                    if (violation.isPresent()) {
                        errors.add(new FieldError(path(prefix, name), violation.get(), sensitive ? null : value));
                        return;
                    }
                }
            });
            return this;
        }
    }
}
