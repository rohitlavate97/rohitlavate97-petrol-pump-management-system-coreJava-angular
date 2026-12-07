package com.petrolpump.entity;

import java.math.BigDecimal;
import java.time.Instant;

/** Rebuilds stored fuel categories (row mappers); application code can't fabricate ids or timestamps. */
public final class FuelCategoryRestorer {

    private FuelCategoryRestorer() {
        throw new AssertionError("Utility class");
    }

    public static FuelCategory restore(long id, String code, String name, String description, BigDecimal pricePerLitre,
                                       boolean active, Instant createdAt, Instant updatedAt) {
        FuelCategory category = new FuelCategory(code, name, description, pricePerLitre);
        category.assignId(id);
        category.markCreated(createdAt);
        category.markUpdated(updatedAt);
        category.restoreActive(active);
        return category;
    }
}
