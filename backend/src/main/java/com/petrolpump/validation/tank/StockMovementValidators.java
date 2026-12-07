package com.petrolpump.validation.tank;

import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.enums.StockAdjustmentDirection;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.util.Arrays;
import java.util.stream.Collectors;

/** Validation for the stock movement endpoints. */
public final class StockMovementValidators {

    public static final int MIN_REASON_LENGTH = 3;
    public static final int MAX_REASON_LENGTH = 255;

    /** Counted after trimming, as stored: "  ok " is too short (matches fuel_stock_transactions_adjustment_reason_check). */
    private static final Rule<String> REASON = Rule.of(value -> {
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        return length >= MIN_REASON_LENGTH && length <= MAX_REASON_LENGTH;
    }, "must be between " + MIN_REASON_LENGTH + " and " + MAX_REASON_LENGTH + " characters");

    public static final Validator<StockMovementRequests.Adjust> ADJUST = Validator.forType(StockMovementRequests.Adjust.class)
            .field("direction", StockMovementRequests.Adjust::direction, Rules.notBlank(),
                    Rules.oneOf(Arrays.stream(StockAdjustmentDirection.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet())))
            .field("quantityLitres", StockMovementRequests.Adjust::quantityLitres, Rules.notNull(), DomainRules.litres())
            .field("reason", StockMovementRequests.Adjust::reason, Rules.notBlank(), REASON)
            .build();

    private StockMovementValidators() {
        throw new AssertionError("Utility class");
    }
}
