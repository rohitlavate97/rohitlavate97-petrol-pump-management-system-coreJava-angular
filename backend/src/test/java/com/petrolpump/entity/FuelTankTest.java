package com.petrolpump.entity;

import com.petrolpump.enums.TankStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelTankTest {

    private static BigDecimal l(String value) {
        return new BigDecimal(value);
    }

    private static FuelTank tank() {
        return new FuelTank(" t1 ", 3, l("20000"), l("2000"));
    }

    @Test
    @DisplayName("a new tank is ACTIVE, empty, with litres at scale 3 and an upper-case number")
    void creation() {
        FuelTank tank = tank();

        assertEquals("T1", tank.tankNumber());
        assertEquals(l("20000.000"), tank.capacityLitres());
        assertEquals(l("0.000"), tank.currentStockLitres());
        assertEquals(TankStatus.ACTIVE, tank.status());
        assertTrue(tank.isEmpty());
    }

    @Test
    @DisplayName("invariants: positive capacity, threshold below capacity, at most 3 decimals")
    void invariants() {
        assertThrows(IllegalArgumentException.class, () -> new FuelTank("T1", 3, l("0"), l("0")));
        assertThrows(IllegalArgumentException.class, () -> new FuelTank("T1", 3, l("1000"), l("1000")));
        assertThrows(IllegalArgumentException.class, () -> new FuelTank("T1", 3, l("1000"), l("-1")));
        assertThrows(IllegalArgumentException.class, () -> new FuelTank("T1", 3, l("1000.0005"), l("0")));
    }

    @Test
    @DisplayName("movements keep 0 <= stock <= capacity and return the new balance")
    void movements() {
        FuelTank tank = tank();

        assertEquals(l("15000.500"), tank.applyMovement(l("15000.5")));
        assertThrows(IllegalArgumentException.class, () -> tank.applyMovement(l("5000")), "over capacity");
        assertThrows(IllegalArgumentException.class, () -> tank.applyMovement(l("-15000.501")), "below empty");
        assertEquals(l("0.000"), tank.applyMovement(l("-15000.5")));
    }

    @Test
    @DisplayName("low stock means strictly below the minimum threshold")
    void lowStock() {
        FuelTank tank = tank();
        tank.applyMovement(l("1999.999"));
        assertTrue(tank.isLowStock());

        tank.applyMovement(l("0.001"));
        assertFalse(tank.isLowStock(), "exactly at the threshold is not low");
    }

    @Test
    @DisplayName("capacity can't drop below the stock or to the threshold")
    void capacity() {
        FuelTank tank = tank();
        tank.applyMovement(l("12000"));

        assertThrows(IllegalArgumentException.class, () -> tank.changeCapacity(l("11999.999")));
        assertThrows(IllegalArgumentException.class, () -> tank.changeCapacity(l("2000")));
        tank.changeCapacity(l("12000"));
        assertEquals(l("12000.000"), tank.capacityLitres());
    }

    @Test
    @DisplayName("restore keeps stored stock and status; copies are independent")
    void restoreAndCopy() {
        FuelTank stored = FuelTankRestorer.restore(4, "T2", 3, l("10000"), l("4500.25"), l("1000"), TankStatus.MAINTENANCE,
                Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z"));
        FuelTank copy = new FuelTank(stored);

        copy.applyMovement(l("-500"));

        assertEquals(l("4500.250"), stored.currentStockLitres());
        assertEquals(TankStatus.MAINTENANCE, copy.status());
        assertEquals(4L, copy.id());
    }
}
