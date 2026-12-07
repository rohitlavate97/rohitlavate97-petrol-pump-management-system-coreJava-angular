package com.petrolpump.dto.dispenser;

import java.time.LocalDate;

/** Request bodies of the dispenser endpoints. */
public final class DispenserRequests {

    private DispenserRequests() {
        throw new AssertionError("Holder class");
    }

    /**
     * {@code POST /dispensers}.
     *
     * @param code         upper-case identifier on the machine, e.g. D1
     * @param make         manufacturer, optional
     * @param serialNumber manufacturer's serial number, optional; unique when present
     * @param installedOn  optional; not in the future (business time zone)
     */
    public record Create(String code, String name, String make, String serialNumber, LocalDate installedOn) {
    }

    /** {@code PUT /dispensers/{id}}: replaces every field except the status; omitted optional fields are cleared. */
    public record Update(String code, String name, String make, String serialNumber, LocalDate installedOn) {
    }

    /** {@code PATCH /dispensers/{id}/status}: ACTIVE, MAINTENANCE or INACTIVE. */
    public record ChangeStatus(String status) {
    }
}
