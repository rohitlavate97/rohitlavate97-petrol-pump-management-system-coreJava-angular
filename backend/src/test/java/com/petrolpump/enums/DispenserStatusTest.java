package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DispenserStatusTest {

    @Test
    @DisplayName("DispenserStatus matches dispensers_status_check")
    void matchesMigration() throws Exception {
        assertEquals(MigrationSql.names(DispenserStatus.class), MigrationSql.lastCheckValues("dispensers_status_check", "status"));
    }

    @Test
    @DisplayName("only an active dispenser dispenses; an inactive one takes no new nozzles")
    void behaviour() {
        Set<DispenserStatus> dispensing = EnumSet.allOf(DispenserStatus.class).stream()
                .filter(DispenserStatus::canDispense).collect(Collectors.toSet());
        Set<DispenserStatus> fittable = EnumSet.allOf(DispenserStatus.class).stream()
                .filter(DispenserStatus::acceptsNewNozzles).collect(Collectors.toSet());

        assertEquals(Set.of(DispenserStatus.ACTIVE), dispensing);
        assertEquals(Set.of(DispenserStatus.ACTIVE, DispenserStatus.MAINTENANCE), fittable);
    }
}
