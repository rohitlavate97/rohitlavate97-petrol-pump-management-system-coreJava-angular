package com.petrolpump.validation.sale;

import com.petrolpump.dto.sale.SaleRequests;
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

class SaleValidatorsTest {

    private static final Instant NOW = Instant.parse("2026-12-08T04:30:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private final SaleValidators validators = new SaleValidators(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("validates nested items, split payments, strategy reference requirements and cancel reason")
    void validation() {
        assertTrue(validators.create().validate(new SaleRequests.Create(
                null,
                new SaleRequests.CustomerInfo("Rohan", "9876543210", "rohan@example.in", "MH12AB1234"),
                1L, TODAY,
                List.of(new SaleRequests.Item(1L, new BigDecimal("10.500"))),
                List.of(
                        new SaleRequests.PaymentInput("CASH", new BigDecimal("500.00"), null),
                        new SaleRequests.PaymentInput("UPI", new BigDecimal("555.00"), "UTR-123456"))))
                .isValid());

        ValidationResult invalid = validators.create().validate(new SaleRequests.Create(
                1L,
                new SaleRequests.CustomerInfo("A", "12345", "bad-email", "!"),
                0L, TODAY.plusDays(1),
                List.of(new SaleRequests.Item(0L, new BigDecimal("10.1234"))),
                List.of(new SaleRequests.PaymentInput("UPI", new BigDecimal("-5"), "12"))));

        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("customer")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("customer.phone")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("businessDate")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("items[0].quantityLitres")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("payments[0].amount")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("payments[0].referenceNumber")));

        assertTrue(SaleValidators.CANCEL.validate(new SaleRequests.Cancel("Meter jammed")).isValid());
        assertEquals(1, SaleValidators.CANCEL.validate(new SaleRequests.Cancel("no")).errors().size());
    }
}
