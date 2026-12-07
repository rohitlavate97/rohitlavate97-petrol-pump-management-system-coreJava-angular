package com.petrolpump.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelCategoryTest {

    private static FuelCategory petrol() {
        return new FuelCategory(" petrol ", " Petrol ", "  ", new BigDecimal("105.5"));
    }

    @Test
    @DisplayName("code upper-cased, names trimmed, blank description dropped, price at scale 2; active by default")
    void normalization() {
        FuelCategory petrol = petrol();

        assertEquals("PETROL", petrol.code());
        assertEquals("Petrol", petrol.name());
        assertNull(petrol.description());
        assertEquals(new BigDecimal("105.50"), petrol.pricePerLitre());
        assertEquals(2, petrol.pricePerLitre().scale());
        assertTrue(petrol.isActive());
    }

    @Test
    @DisplayName("BigDecimal.equals compares scale; prices are therefore compared by value")
    void bigDecimalEquality() {
        assertNotEquals(new BigDecimal("105.5"), new BigDecimal("105.50"), "equals sees scale 1 vs 2");
        assertEquals(0, new BigDecimal("105.5").compareTo(new BigDecimal("105.50")));

        assertThrows(IllegalArgumentException.class, () -> petrol().changePrice(new BigDecimal("105.500")),
                "the same price written differently is still unchanged");
    }

    @Test
    @DisplayName("prices must be positive with at most two decimals - never silently rounded")
    void invalidPrices() {
        assertThrows(IllegalArgumentException.class, () -> new FuelCategory("X", "X", null, BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new FuelCategory("X", "X", null, new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> new FuelCategory("X", "X", null, new BigDecimal("105.555")));
    }

    @Test
    @DisplayName("changePrice returns the previous price")
    void changePrice() {
        FuelCategory petrol = petrol();

        assertEquals(new BigDecimal("105.50"), petrol.changePrice(new BigDecimal("106.2")));
        assertEquals(new BigDecimal("106.20"), petrol.pricePerLitre());
    }

    @Test
    @DisplayName("activation toggles; copies are independent")
    void activationAndCopy() {
        FuelCategory original = petrol();
        FuelCategory copy = new FuelCategory(original);

        copy.deactivate();
        copy.changeDetails("XP95", "Premium", "High octane");

        assertTrue(original.isActive());
        assertFalse(copy.isActive());
        assertEquals("PETROL", original.code());
    }

    @Test
    @DisplayName("restore rebuilds stored state")
    void restore() {
        Instant created = Instant.parse("2026-11-01T00:00:00Z");

        FuelCategory stored = FuelCategoryRestorer.restore(3, "DIESEL", "Diesel", null, new BigDecimal("92.35"), false,
                created, created.plusSeconds(60));

        assertEquals(3L, stored.id());
        assertFalse(stored.isActive());
        assertEquals(created, stored.createdAt());
    }
}
