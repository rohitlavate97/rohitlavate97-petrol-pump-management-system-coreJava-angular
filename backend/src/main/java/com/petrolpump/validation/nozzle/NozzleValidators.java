package com.petrolpump.validation.nozzle;

import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.stream.Collectors;

/** Validation for the nozzle endpoints. */
public final class NozzleValidators {

    private static final Rule<Integer> NUMBER = Rules.between(FuelNozzle.MIN_NUMBER, FuelNozzle.MAX_NUMBER);
    private static final Rule<Long> ID = Rules.min(1L);
    private static final Rule<BigDecimal> METER = Rules.positiveOrZero().and(Rules.maxDecimalPlaces(FuelNozzle.METER_SCALE))
            .and(Rules.max(FuelNozzle.MAX_METER_READING));

    public static final Validator<NozzleRequests.Create> CREATE = Validator.forType(NozzleRequests.Create.class)
            .field("nozzleNumber", NozzleRequests.Create::nozzleNumber, Rules.notNull(), NUMBER)
            .field("tankId", NozzleRequests.Create::tankId, Rules.notNull(), ID)
            .field("openingMeterReading", NozzleRequests.Create::openingMeterReading, METER)
            .build();

    public static final Validator<NozzleRequests.Update> UPDATE = Validator.forType(NozzleRequests.Update.class)
            .field("nozzleNumber", NozzleRequests.Update::nozzleNumber, Rules.notNull(), NUMBER)
            .field("tankId", NozzleRequests.Update::tankId, Rules.notNull(), ID)
            .build();

    public static final Validator<NozzleRequests.ChangeStatus> CHANGE_STATUS = Validator.forType(NozzleRequests.ChangeStatus.class)
            .field("status", NozzleRequests.ChangeStatus::status, Rules.notBlank(),
                    Rules.oneOf(Arrays.stream(NozzleStatus.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet())))
            .build();

    private NozzleValidators() {
        throw new AssertionError("Utility class");
    }
}
