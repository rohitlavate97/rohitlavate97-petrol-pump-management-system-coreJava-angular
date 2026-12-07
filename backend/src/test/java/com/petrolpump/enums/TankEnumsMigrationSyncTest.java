package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tank enums must match the CHECK constraints. Later migrations widen the movement types, so the
 * <em>last</em> definition across all migrations is the one that counts.
 */
class TankEnumsMigrationSyncTest {

    @Test
    @DisplayName("TankStatus matches fuel_tanks_status_check")
    void tankStatus() throws Exception {
        assertEquals(MigrationSql.names(TankStatus.class), MigrationSql.lastCheckValues("fuel_tanks_status_check", "status"));
    }

    @Test
    @DisplayName("StockMovementType matches the latest fuel_stock_transactions_type_check")
    void movementTypes() throws Exception {
        assertEquals(MigrationSql.names(StockMovementType.class), MigrationSql.lastCheckValues("fuel_stock_transactions_type_check", "movement_type"));
    }
}
