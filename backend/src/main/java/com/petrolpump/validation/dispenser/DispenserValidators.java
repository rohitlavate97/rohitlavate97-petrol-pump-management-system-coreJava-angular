package com.petrolpump.validation.dispenser;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Validation for the dispenser endpoints. An instance, not constants: "not in the future" needs the
 * application clock, whose zone is the business time zone.
 */
public final class DispenserValidators {

    public static final Pattern CODE = Pattern.compile("[A-Z0-9][A-Z0-9_-]{0,19}");
    /** Letters, digits and the usual separators; case is normalized on save. */
    public static final Pattern SERIAL_NUMBER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9/._-]{0,59}");
    public static final LocalDate EARLIEST_INSTALLATION = LocalDate.of(1950, 1, 1);

    private static final Rule<String> CODE_RULE = Rules.matches(CODE,
            "must be 1-20 upper-case letters, digits, '_' or '-', starting with a letter or digit");
    private static final Rule<String> SERIAL_RULE = Rules.matches(SERIAL_NUMBER,
            "must be 1-60 letters, digits, '/', '.', '_' or '-', starting with a letter or digit");

    private final Validator<DispenserRequests.Create> create;
    private final Validator<DispenserRequests.Update> update;

    public static final Validator<DispenserRequests.ChangeStatus> CHANGE_STATUS = Validator.forType(DispenserRequests.ChangeStatus.class)
            .field("status", DispenserRequests.ChangeStatus::status, Rules.notBlank(),
                    Rules.oneOf(Arrays.stream(DispenserStatus.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet())))
            .build();

    public DispenserValidators(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        Rule<LocalDate> installed = Rules.<LocalDate>min(EARLIEST_INSTALLATION).and(Rules.notInFuture(clock));
        this.create = Validator.forType(DispenserRequests.Create.class)
                .field("code", DispenserRequests.Create::code, Rules.notBlank(), CODE_RULE)
                .field("name", DispenserRequests.Create::name, Rules.notBlank(), Rules.maxLength(100))
                .field("make", DispenserRequests.Create::make, Rules.maxLength(100))
                .field("serialNumber", DispenserRequests.Create::serialNumber, SERIAL_RULE)
                .field("installedOn", DispenserRequests.Create::installedOn, installed)
                .build();
        this.update = Validator.forType(DispenserRequests.Update.class)
                .field("code", DispenserRequests.Update::code, Rules.notBlank(), CODE_RULE)
                .field("name", DispenserRequests.Update::name, Rules.notBlank(), Rules.maxLength(100))
                .field("make", DispenserRequests.Update::make, Rules.maxLength(100))
                .field("serialNumber", DispenserRequests.Update::serialNumber, SERIAL_RULE)
                .field("installedOn", DispenserRequests.Update::installedOn, installed)
                .build();
    }

    public Validator<DispenserRequests.Create> create() {
        return create;
    }

    public Validator<DispenserRequests.Update> update() {
        return update;
    }
}
