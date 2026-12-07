package com.petrolpump.validation.maintenance;

import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.entity.NozzleMaintenanceLog;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validation for nozzle maintenance endpoints. Needs the application {@link Clock} so timestamps
 * are checked against the clock rather than wall time.
 */
public final class NozzleMaintenanceValidators {

    public static final int MIN_TEXT_LENGTH = 3;
    public static final int MAX_TEXT_LENGTH = 500;
    public static final int MAX_PERFORMER_LENGTH = 100;
    public static final Instant EARLIEST_TIMESTAMP = Instant.parse("1950-01-01T00:00:00Z");

    private static final Set<String> TYPES = Arrays.stream(MaintenanceType.values())
            .map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    private static final Rule<String> TEXT = Rule.of(value -> {
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        return length >= MIN_TEXT_LENGTH && length <= MAX_TEXT_LENGTH;
    }, "must be between " + MIN_TEXT_LENGTH + " and " + MAX_TEXT_LENGTH + " characters");

    private static final Rule<BigDecimal> COST = Rules.positiveOrZero()
            .and(Rules.maxDecimalPlaces(NozzleMaintenanceLog.COST_SCALE))
            .and(Rules.max(NozzleMaintenanceLog.MAX_COST));

    public static final Validator<NozzleMaintenanceRequests.Cancel> CANCEL = Validator.forType(NozzleMaintenanceRequests.Cancel.class)
            .field("reason", NozzleMaintenanceRequests.Cancel::reason, Rules.notBlank(), TEXT)
            .build();

    private final Validator<NozzleMaintenanceRequests.Start> start;
    private final Validator<NozzleMaintenanceRequests.Complete> complete;

    public NozzleMaintenanceValidators(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        Rule<Instant> timestamp = Rules.<Instant>min(EARLIEST_TIMESTAMP)
                .and(Rule.of(value -> !value.isAfter(clock.instant()), "must not be in the future"));
        this.start = Validator.forType(NozzleMaintenanceRequests.Start.class)
                .field("maintenanceType", NozzleMaintenanceRequests.Start::maintenanceType, Rules.notBlank(), Rules.oneOf(TYPES))
                .field("description", NozzleMaintenanceRequests.Start::description, Rules.notBlank(), TEXT)
                .field("startedAt", NozzleMaintenanceRequests.Start::startedAt, timestamp)
                .field("performedBy", NozzleMaintenanceRequests.Start::performedBy, Rules.maxLength(MAX_PERFORMER_LENGTH))
                .build();
        this.complete = Validator.forType(NozzleMaintenanceRequests.Complete.class)
                .field("cost", NozzleMaintenanceRequests.Complete::cost, COST)
                .field("completedAt", NozzleMaintenanceRequests.Complete::completedAt, timestamp)
                .field("performedBy", NozzleMaintenanceRequests.Complete::performedBy, Rules.maxLength(MAX_PERFORMER_LENGTH))
                .field("notes", NozzleMaintenanceRequests.Complete::notes, Rules.maxLength(MAX_TEXT_LENGTH))
                .build();
    }

    public Validator<NozzleMaintenanceRequests.Start> start() {
        return start;
    }

    public Validator<NozzleMaintenanceRequests.Complete> complete() {
        return complete;
    }
}
