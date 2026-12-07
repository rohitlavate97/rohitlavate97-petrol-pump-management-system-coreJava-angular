package com.petrolpump.entity;

import com.petrolpump.dto.tank.StockMovementResponse;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.mapper.StockMovementMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StockMovementTest {

    private static final Instant AT = Instant.parse("2026-12-07T06:00:00Z");

    @Test
    @DisplayName("requires referenceType and referenceId together and maps both to the response")
    void referencePair() {
        assertThrows(IllegalArgumentException.class, () -> new StockMovement(1, 2, StockMovementType.PURCHASE,
                new BigDecimal("5000.000"), new BigDecimal("10000.000"), "Invoice", "FUEL_PURCHASE", null, 5L, AT));
        assertThrows(IllegalArgumentException.class, () -> new StockMovement(1, 2, StockMovementType.PURCHASE,
                new BigDecimal("5000.000"), new BigDecimal("10000.000"), "Invoice", null, 12L, 5L, AT));

        StockMovement linked = new StockMovement(1, 2, StockMovementType.PURCHASE,
                new BigDecimal("5000.000"), new BigDecimal("10000.000"), "Invoice INV-1", "FUEL_PURCHASE", 12L, 5L, AT);
        StockMovementResponse dto = StockMovementMapper.toResponse(linked);
        assertEquals("FUEL_PURCHASE", dto.referenceType());
        assertEquals(12L, dto.referenceId());

        StockMovement plain = new StockMovement(2, 2, StockMovementType.OPENING,
                new BigDecimal("5000.000"), new BigDecimal("5000.000"), "Opening", 5L, AT);
        assertNull(plain.referenceType());
        assertNull(plain.referenceId());
    }
}
