package com.petrolpump.dto.nozzle;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A nozzle with what the forecourt needs to know about it.
 *
 * @param label       dispenser code and number, e.g. {@code D1-N2}
 * @param canDispense the nozzle, its dispenser and its tank are all in service
 */
@JsonPropertyOrder({"id", "label", "dispenserId", "dispenserCode", "nozzleNumber", "tankId", "tankNumber", "fuelCategoryId",
        "fuelCategoryCode", "fuelCategoryName", "openingMeterReading", "currentMeterReading", "status", "canDispense",
        "createdAt", "updatedAt"})
public record NozzleResponse(long id, String label, long dispenserId, String dispenserCode, int nozzleNumber, long tankId,
                             String tankNumber, long fuelCategoryId, String fuelCategoryCode, String fuelCategoryName,
                             BigDecimal openingMeterReading, BigDecimal currentMeterReading, String status, boolean canDispense,
                             Instant createdAt, Instant updatedAt) {
}
