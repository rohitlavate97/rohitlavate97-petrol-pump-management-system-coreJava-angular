package com.petrolpump.dto.fuel;

import java.math.BigDecimal;

/** Request bodies of the fuel category endpoints. */
public final class FuelCategoryRequests {

    private FuelCategoryRequests() {
        throw new AssertionError("Holder class");
    }

    /** {@code POST /fuel-categories}. */
    public record Create(String code, String name, String description, BigDecimal pricePerLitre) {
    }

    /** {@code PUT /fuel-categories/{id}}: everything except price and status, which have their own endpoints. */
    public record Update(String code, String name, String description) {
    }

    /** {@code PATCH /fuel-categories/{id}/status}. */
    public record ChangeStatus(Boolean active) {
    }

    /** {@code PATCH /fuel-categories/{id}/price}: the reason is kept in the price history. */
    public record ChangePrice(BigDecimal pricePerLitre, String reason) {
    }
}
