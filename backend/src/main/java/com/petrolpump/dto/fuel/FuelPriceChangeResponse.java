package com.petrolpump.dto.fuel;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;

/** One price-history entry; {@code oldPrice} is null for the price set at creation. */
@JsonPropertyOrder({"id", "oldPrice", "newPrice", "effectiveFrom", "changedByUserId", "reason"})
public record FuelPriceChangeResponse(long id, BigDecimal oldPrice, BigDecimal newPrice, Instant effectiveFrom,
                                      Long changedByUserId, String reason) {
}
