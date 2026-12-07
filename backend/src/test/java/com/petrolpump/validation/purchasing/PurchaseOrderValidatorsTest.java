package com.petrolpump.validation.purchasing;

import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.validation.ValidationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchaseOrderValidatorsTest {

    private static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private final PurchaseOrderValidators validators = new PurchaseOrderValidators(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("validates nested items, future orderDate, inverted delivery date and cancellation reason")
    void validation() {
        PurchaseOrderRequests.Item validItem = new PurchaseOrderRequests.Item(1L, new BigDecimal("5000"),
                new BigDecimal("95.50"), new BigDecimal("18"));
        assertTrue(validators.create().validate(new PurchaseOrderRequests.Create(
                null, 1L, TODAY, TODAY.plusDays(1), "Urgent", false, List.of(validItem))).isValid());

        ValidationResult emptyItems = validators.create().validate(new PurchaseOrderRequests.Create(
                "PO-1", 1L, TODAY.plusDays(1), TODAY, null, null, List.of()));
        assertEquals(3, emptyItems.errors().size());

        ValidationResult badItem = validators.create().validate(new PurchaseOrderRequests.Create(
                "PO-1", 1L, TODAY, TODAY, null, null,
                List.of(new PurchaseOrderRequests.Item(0L, new BigDecimal("-1"), new BigDecimal("10.125"), new BigDecimal("101")))));
        assertEquals(4, badItem.errors().size());
        assertTrue(badItem.errors().stream().anyMatch(e -> e.field().equals("items[0].quantityLitres")));

        assertTrue(PurchaseOrderValidators.CHANGE_STATUS.validate(
                new PurchaseOrderRequests.ChangeStatus("SUBMITTED", null)).isValid());
        assertEquals(1, PurchaseOrderValidators.CHANGE_STATUS.validate(
                new PurchaseOrderRequests.ChangeStatus("CANCELLED", "  ")).errors().size());
        assertTrue(PurchaseOrderValidators.CHANGE_STATUS.validate(
                new PurchaseOrderRequests.ChangeStatus("CANCELLED", "Vendor unavailable")).isValid());
    }
}
