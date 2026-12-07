package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaintenanceEnumsTest {

    @Test
    @DisplayName("MaintenanceType matches nozzle_maintenance_logs_type_check")
    void typeMatchesMigration() throws Exception {
        assertEquals(MigrationSql.names(MaintenanceType.class),
                MigrationSql.lastCheckValues("nozzle_maintenance_logs_type_check", "maintenance_type"));
    }

    @Test
    @DisplayName("MaintenanceStatus matches nozzle_maintenance_logs_status_check")
    void statusMatchesMigration() throws Exception {
        assertEquals(MigrationSql.names(MaintenanceStatus.class),
                MigrationSql.lastCheckValues("nozzle_maintenance_logs_status_check", "status"));
    }

    @Test
    @DisplayName("state transitions are one-way out of IN_PROGRESS")
    void transitions() {
        assertTrue(MaintenanceStatus.IN_PROGRESS.isOpen());
        assertFalse(MaintenanceStatus.IN_PROGRESS.isTerminal());
        assertTrue(MaintenanceStatus.IN_PROGRESS.canTransitionTo(MaintenanceStatus.COMPLETED));
        assertTrue(MaintenanceStatus.IN_PROGRESS.canTransitionTo(MaintenanceStatus.CANCELLED));
        assertFalse(MaintenanceStatus.IN_PROGRESS.canTransitionTo(MaintenanceStatus.IN_PROGRESS));

        for (MaintenanceStatus terminal : new MaintenanceStatus[]{MaintenanceStatus.COMPLETED, MaintenanceStatus.CANCELLED}) {
            assertFalse(terminal.isOpen());
            assertTrue(terminal.isTerminal());
            for (MaintenanceStatus target : MaintenanceStatus.values()) {
                assertFalse(terminal.canTransitionTo(target), terminal + " must not transition to " + target);
            }
        }
    }
}
