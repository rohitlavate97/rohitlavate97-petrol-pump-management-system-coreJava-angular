package com.petrolpump.dto.fuel;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;

@JsonPropertyOrder({"id", "code", "name", "description", "pricePerLitre", "active", "createdAt", "updatedAt"})
public record FuelCategoryResponse(long id, String code, String name, String description, BigDecimal pricePerLitre,
                                   boolean active, Instant createdAt, Instant updatedAt) {
}
