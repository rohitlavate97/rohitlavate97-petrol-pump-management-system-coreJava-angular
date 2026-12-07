package com.petrolpump.mapper;

import com.petrolpump.dto.fuel.FuelCategoryResponse;
import com.petrolpump.dto.fuel.FuelPriceChangeResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelPriceChange;

public final class FuelCategoryMapper {

    private FuelCategoryMapper() {
        throw new AssertionError("Utility class");
    }

    public static FuelCategoryResponse toResponse(FuelCategory category) {
        return new FuelCategoryResponse(category.id(), category.code(), category.name(), category.description(),
                category.pricePerLitre(), category.isActive(), category.createdAt(), category.updatedAt());
    }

    public static FuelPriceChangeResponse toResponse(FuelPriceChange change) {
        return new FuelPriceChangeResponse(change.id(), change.oldPrice(), change.newPrice(), change.effectiveFrom(),
                change.changedByUserId(), change.reason());
    }
}
