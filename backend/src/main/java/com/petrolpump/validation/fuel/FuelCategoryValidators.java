package com.petrolpump.validation.fuel;

import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

/** Validation for the fuel category endpoints. Codes are upper-case identifiers such as PETROL or XP95. */
public final class FuelCategoryValidators {

    public static final Validator<FuelCategoryRequests.Create> CREATE = Validator.forType(FuelCategoryRequests.Create.class)
            .field("code", FuelCategoryRequests.Create::code, Rules.notBlank(), DomainRules.code())
            .field("name", FuelCategoryRequests.Create::name, Rules.notBlank(), Rules.length(2, 60))
            .field("description", FuelCategoryRequests.Create::description, Rules.maxLength(255))
            .field("pricePerLitre", FuelCategoryRequests.Create::pricePerLitre, Rules.notNull(), DomainRules.pricePerLitre())
            .build();

    public static final Validator<FuelCategoryRequests.Update> UPDATE = Validator.forType(FuelCategoryRequests.Update.class)
            .field("code", FuelCategoryRequests.Update::code, Rules.notBlank(), DomainRules.code())
            .field("name", FuelCategoryRequests.Update::name, Rules.notBlank(), Rules.length(2, 60))
            .field("description", FuelCategoryRequests.Update::description, Rules.maxLength(255))
            .build();

    public static final Validator<FuelCategoryRequests.ChangeStatus> CHANGE_STATUS =
            Validator.forType(FuelCategoryRequests.ChangeStatus.class)
                    .field("active", FuelCategoryRequests.ChangeStatus::active, Rules.notNull())
                    .build();

    public static final Validator<FuelCategoryRequests.ChangePrice> CHANGE_PRICE =
            Validator.forType(FuelCategoryRequests.ChangePrice.class)
                    .field("pricePerLitre", FuelCategoryRequests.ChangePrice::pricePerLitre, Rules.notNull(), DomainRules.pricePerLitre())
                    .field("reason", FuelCategoryRequests.ChangePrice::reason, Rules.notBlank(), Rules.length(3, 255))
                    .build();

    private FuelCategoryValidators() {
        throw new AssertionError("Utility class");
    }
}
