package com.petrolpump.validation.purchasing;

import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Validation for the supplier endpoints. */
public final class SupplierValidators {

    public static final Pattern CODE = Pattern.compile("[A-Z0-9][A-Z0-9_-]{1,19}");

    private static final Rule<String> CODE_RULE = Rules.matches(CODE,
            "must be 2-20 upper-case letters, digits, '_' or '-', starting with a letter or digit");
    private static final Rule<String> NAME_RULE = Rule.of(value -> {
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        return length >= 2 && length <= 120;
    }, "must be between 2 and 120 characters");

    public static final Validator<SupplierRequests.Create> CREATE = Validator.forType(SupplierRequests.Create.class)
            .field("code", SupplierRequests.Create::code, Rules.notBlank(), CODE_RULE)
            .field("name", SupplierRequests.Create::name, Rules.notBlank(), NAME_RULE)
            .field("gstin", SupplierRequests.Create::gstin, DomainRules.gstin())
            .field("contactPerson", SupplierRequests.Create::contactPerson, Rules.maxLength(100))
            .field("phone", SupplierRequests.Create::phone, DomainRules.indianMobile())
            .field("email", SupplierRequests.Create::email, DomainRules.email())
            .field("address", SupplierRequests.Create::address, Rules.maxLength(500))
            .build();

    public static final Validator<SupplierRequests.Update> UPDATE = Validator.forType(SupplierRequests.Update.class)
            .field("code", SupplierRequests.Update::code, Rules.notBlank(), CODE_RULE)
            .field("name", SupplierRequests.Update::name, Rules.notBlank(), NAME_RULE)
            .field("gstin", SupplierRequests.Update::gstin, DomainRules.gstin())
            .field("contactPerson", SupplierRequests.Update::contactPerson, Rules.maxLength(100))
            .field("phone", SupplierRequests.Update::phone, DomainRules.indianMobile())
            .field("email", SupplierRequests.Update::email, DomainRules.email())
            .field("address", SupplierRequests.Update::address, Rules.maxLength(500))
            .build();

    public static final Validator<SupplierRequests.ChangeStatus> CHANGE_STATUS =
            Validator.forType(SupplierRequests.ChangeStatus.class)
                    .field("status", SupplierRequests.ChangeStatus::status, Rules.notBlank(),
                            Rules.oneOf(Arrays.stream(SupplierStatus.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet())))
                    .build();

    private SupplierValidators() {
        throw new AssertionError("Utility class");
    }
}
