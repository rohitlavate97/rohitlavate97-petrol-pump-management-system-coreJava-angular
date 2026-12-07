package com.petrolpump.dto.nozzle;

import java.math.BigDecimal;

/** Request bodies of the nozzle endpoints. */
public final class NozzleRequests {

    private NozzleRequests() {
        throw new AssertionError("Holder class");
    }

    /**
     * {@code POST /dispensers/{id}/nozzles}.
     *
     * @param nozzleNumber        1-99, unique on the dispenser
     * @param tankId              the tank it draws from; its fuel is the nozzle's fuel
     * @param openingMeterReading the totalizer when fitted; omitted means a new meter at 0
     */
    public record Create(Integer nozzleNumber, Long tankId, BigDecimal openingMeterReading) {
    }

    /** {@code PUT /nozzles/{id}}: number and tank; the tank only changes while the nozzle is out of service. */
    public record Update(Integer nozzleNumber, Long tankId) {
    }

    /** {@code PATCH /nozzles/{id}/status}: ACTIVE, MAINTENANCE or INACTIVE. */
    public record ChangeStatus(String status) {
    }
}
