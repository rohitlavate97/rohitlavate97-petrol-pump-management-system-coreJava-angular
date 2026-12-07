package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NozzleStatusTest {

    @Test
    @DisplayName("NozzleStatus matches fuel_nozzles_status_check")
    void matchesMigration() throws Exception {
        assertEquals(MigrationSql.names(NozzleStatus.class), MigrationSql.lastCheckValues("fuel_nozzles_status_check", "status"));
    }

    @Test
    @DisplayName("only an active nozzle sells, and only a nozzle that can't sell may be moved to another tank")
    void nozzleBehaviour() {
        assertEquals(Set.of(NozzleStatus.ACTIVE), Arrays.stream(NozzleStatus.values()).filter(NozzleStatus::canDispense)
                .collect(Collectors.toSet()));
        assertEquals(Set.of(NozzleStatus.MAINTENANCE, NozzleStatus.INACTIVE), Arrays.stream(NozzleStatus.values())
                .filter(NozzleStatus::allowsTankChange).collect(Collectors.toSet()));
    }

    @Test
    @DisplayName("tanks: only an active tank dispenses; an inactive tank feeds no new nozzle")
    void tankBehaviour() {
        assertEquals(Set.of(TankStatus.ACTIVE), Arrays.stream(TankStatus.values()).filter(TankStatus::canDispense)
                .collect(Collectors.toSet()));
        assertEquals(Set.of(TankStatus.ACTIVE, TankStatus.MAINTENANCE), Arrays.stream(TankStatus.values())
                .filter(TankStatus::canFeedNewNozzles).collect(Collectors.toSet()));
    }
}
