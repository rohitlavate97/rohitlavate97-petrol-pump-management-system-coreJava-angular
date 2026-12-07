package com.petrolpump.validation;

import com.petrolpump.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValidatorTest {

    record CreateFuelCategory(String name, String code, BigDecimal pricePerLitre) {
    }

    record LeaveRequest(LocalDate startDate, LocalDate endDate) {
    }

    record ChangePassword(String currentPassword, String newPassword) {
    }

    private static final Validator<CreateFuelCategory> CATEGORY = Validator.forType(CreateFuelCategory.class)
            .field("name", CreateFuelCategory::name, Rules.notBlank(), Rules.length(2, 50))
            .field("code", CreateFuelCategory::code, Rules.notBlank(), DomainRules.code())
            .field("pricePerLitre", CreateFuelCategory::pricePerLitre, Rules.notNull(), DomainRules.pricePerLitre())
            .build();

    @Test
    @DisplayName("a valid object has no errors and validateOrThrow returns it")
    void valid() {
        CreateFuelCategory petrol = new CreateFuelCategory("Petrol", "PETROL", new BigDecimal("105.50"));

        assertTrue(CATEGORY.validate(petrol).isValid());
        assertSame(petrol, CATEGORY.validateOrThrow(petrol));
    }

    @Test
    @DisplayName("collects errors for all fields, one per field, in declaration order")
    void collectsAllErrors() {
        ValidationResult result = CATEGORY.validate(new CreateFuelCategory(" ", "pe trol", new BigDecimal("-5")));

        assertEquals(List.of(
                new FieldError("name", "must not be blank", " "),
                new FieldError("code", "must be 2-20 characters: uppercase letters, digits or underscores", "pe trol"),
                new FieldError("pricePerLitre", "must be greater than 0", new BigDecimal("-5"))), result.errors());
    }

    @Test
    @DisplayName("presence failure stops further rules for that field")
    void firstFailurePerField() {
        ValidationResult result = CATEGORY.validate(new CreateFuelCategory("Petrol", "PETROL", null));

        assertEquals(List.of(new FieldError("pricePerLitre", "must not be null", null)), result.errors());
    }

    @Test
    @DisplayName("validateOrThrow raises a 422 ValidationException with every error")
    void throwsValidationException() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> CATEGORY.validateOrThrow(new CreateFuelCategory(null, null, null)));

        assertEquals(422, e.status());
        assertEquals(3, e.fieldErrors().size());
    }

    @Test
    @DisplayName("cross-field checks are reported under the named field")
    void crossField() {
        Validator<LeaveRequest> leave = Validator.forType(LeaveRequest.class)
                .field("startDate", LeaveRequest::startDate, Rules.notNull())
                .field("endDate", LeaveRequest::endDate, Rules.notNull())
                .check("endDate", r -> r.startDate() == null || r.endDate() == null || !r.endDate().isBefore(r.startDate()),
                        "must not be before startDate")
                .build();

        assertTrue(leave.validate(new LeaveRequest(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3))).isValid());
        assertEquals(List.of(new FieldError("endDate", "must not be before startDate", null)),
                leave.validate(new LeaveRequest(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 1))).errors());
        assertEquals(1, leave.validate(new LeaveRequest(null, LocalDate.of(2026, 12, 1))).errors().size());
    }

    @Test
    @DisplayName("sensitive fields never echo their value")
    void sensitiveField() {
        Validator<ChangePassword> validator = Validator.forType(ChangePassword.class)
                .sensitiveField("currentPassword", ChangePassword::currentPassword, Rules.notBlank())
                .sensitiveField("newPassword", ChangePassword::newPassword, Rules.length(12, 128))
                .build();

        List<FieldError> errors = validator.validate(new ChangePassword("", "too-short")).errors();

        assertEquals(2, errors.size());
        assertNull(errors.get(0).rejectedValue());
        assertNull(errors.get(1).rejectedValue());
        assertEquals("must be between 12 and 128 characters", errors.get(1).message());
    }

    @Test
    @DisplayName("a field without rules is a programming error caught at build time")
    void fieldNeedsRules() {
        assertThrows(IllegalArgumentException.class,
                () -> Validator.forType(CreateFuelCategory.class).field("name", CreateFuelCategory::name));
    }

    @Test
    @DisplayName("ValidationResult copies its errors; valid() is shared")
    void result() {
        assertSame(ValidationResult.valid(), CATEGORY.validate(new CreateFuelCategory("Diesel", "DIESEL", BigDecimal.TEN)));
        assertThrows(UnsupportedOperationException.class,
                () -> CATEGORY.validate(new CreateFuelCategory(null, "X1", null)).errors().clear());
    }

    @Test
    @DisplayName("object rules see the whole object, report under a field and never echo values")
    void objectRule() {
        Validator<ChangePassword> validator = Validator.forType(ChangePassword.class)
                .sensitiveField("newPassword", ChangePassword::newPassword, Rules.notBlank())
                .objectRule("newPassword", request -> request.newPassword() != null
                        && request.newPassword().equals(request.currentPassword())
                        ? Optional.of("must differ from the current password")
                        : Optional.empty())
                .build();

        List<FieldError> errors = validator.validate(new ChangePassword("same-secret", "same-secret")).errors();

        assertEquals(List.of(new FieldError("newPassword", "must differ from the current password", null)), errors);
        assertTrue(validator.validate(new ChangePassword("old-secret", "new-secret")).isValid());
    }
}
