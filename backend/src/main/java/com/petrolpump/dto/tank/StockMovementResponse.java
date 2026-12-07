package com.petrolpump.dto.tank;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One ledger row.
 *
 * @param quantityLitres     signed: + into the tank, - out of it
 * @param balanceAfterLitres the tank's stock right after this movement
 */
@JsonPropertyOrder({"id", "tankId", "type", "quantityLitres", "balanceAfterLitres", "reason", "createdBy", "createdAt"})
public record StockMovementResponse(long id, long tankId, String type, BigDecimal quantityLitres, BigDecimal balanceAfterLitres,
                                    String reason, Long createdBy, Instant createdAt) {
}
