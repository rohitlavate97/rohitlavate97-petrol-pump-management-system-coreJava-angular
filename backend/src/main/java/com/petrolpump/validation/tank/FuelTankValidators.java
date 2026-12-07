package com.petrolpump.validation.tank;

import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Validation for the fuel tank endpoints. Tank numbers are upper-case, e.g. T1 or T2-DSL. */
public final class FuelTankValidators {

    public static final Pattern TANK_NUMBER = Pattern.compile("[A-Z0-9][A-Z0-9_-]{0,19}");
    private static final BigDecimal MAX_LITRES = new BigDecimal("1000000");

    /** Zero allowed (threshold, opening stock); at most three decimals; bounded. */
    static Rule<BigDecimal> litresOrZero() {
        return Rules.<BigDecimal>positiveOrZero().and(Rules.maxDecimalPlaces(3)).and(Rules.max(MAX_LITRES));
    }

    private static final Rule<String> NUMBER = Rules.matches(TANK_NUMBER,
            "must be 1-20 upper-case letters, digits, '_' or '-', starting with a letter or digit");

    public static final Validator<FuelTankRequests.Create> CREATE = Validator.forType(FuelTankRequests.Create.class)
            .field("tankNumber", FuelTankRequests.Create::tankNumber, Rules.notBlank(), NUMBER)
            .field("fuelCategoryId", FuelTankRequests.Create::fuelCategoryId, Rules.notNull(), Rules.min(1L))
            .field("capacityLitres", FuelTankRequests.Create::capacityLitres, Rules.notNull(), DomainRules.litres())
            .field("minThresholdLitres", FuelTankRequests.Create::minThresholdLitres, Rules.notNull(), litresOrZero())
            .field("openingStockLitres", FuelTankRequests.Create::openingStockLitres, litresOrZero())
            .build();

    public static final Validator<FuelTankRequests.Update> UPDATE = Validator.forType(FuelTankRequests.Update.class)
            .field("tankNumber", FuelTankRequests.Update::tankNumber, Rules.notBlank(), NUMBER)
            .field("fuelCategoryId", FuelTankRequests.Update::fuelCategoryId, Rules.notNull(), Rules.min(1L))
            .field("capacityLitres", FuelTankRequests.Update::capacityLitres, Rules.notNull(), DomainRules.litres())
            .field("minThresholdLitres", FuelTankRequests.Update::minThresholdLitres, Rules.notNull(), litresOrZero())
            .build();

    public static final Validator<FuelTankRequests.ChangeStatus> CHANGE_STATUS = Validator.forType(FuelTankRequests.ChangeStatus.class)
            .field("status", FuelTankRequests.ChangeStatus::status, Rules.notBlank(),
                    Rules.oneOf(Arrays.stream(TankStatus.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet())))
            .build();

    private FuelTankValidators() {
        throw new AssertionError("Utility class");
    }
}
