package com.petrolpump.dto.dispenser;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A dispenser.
 *
 * @param canDispense whether sales may be recorded on it in its current status
 */
@JsonPropertyOrder({"id", "code", "name", "make", "serialNumber", "installedOn", "status", "canDispense", "createdAt", "updatedAt"})
public record DispenserResponse(long id, String code, String name, String make, String serialNumber, LocalDate installedOn,
                                String status, boolean canDispense, Instant createdAt, Instant updatedAt) {
}
