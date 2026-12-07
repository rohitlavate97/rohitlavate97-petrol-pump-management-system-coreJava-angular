package com.petrolpump.validation.purchasing;

import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.validation.ValidationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelPurchaseValidatorsTest {

    private static final Instant NOW = Instant.parse("2026-12-07T08:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private final FuelPurchaseValidators validators = new FuelPurchaseValidators(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("validates receive payload, invoice date bounds, scale and initial payment consistency")
    void receiveValidation() {
        assertTrue(validators.receive().validate(new FuelPurchaseRequests.Receive(
                1L, 5L, null, 2L, "IOCL/26-27/001", TODAY,
                new BigDecimal("4000.500"), new BigDecimal("95.25"), new BigDecimal("18.00"),
                "UNPAID", null, null, "Morning tanker")).isValid());

        ValidationResult invalid = validators.receive().validate(new FuelPurchaseRequests.Receive(
                0L, 0L, 0L, null, "   ", TODAY.plusDays(1),
                new BigDecimal("100.1234"), new BigDecimal("90.005"), new BigDecimal("105"),
                "PARTIALLY_PAID", null, null, null));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("supplierId")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("tankId")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("invoiceNumber")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("invoiceDate")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("quantityLitres")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("unitPrice")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("taxRate")));
        assertTrue(invalid.errors().stream().anyMatch(e -> e.field().equals("paidAmount")));

        ValidationResult unpaidWithPaidAmount = validators.receive().validate(new FuelPurchaseRequests.Receive(
                1L, null, null, 2L, "INV-2", TODAY,
                new BigDecimal("1000"), new BigDecimal("90.00"), null,
                null, new BigDecimal("100.00"), null, null));
        assertEquals(1, unpaidWithPaidAmount.errors().size());
        assertEquals("paidAmount", unpaidWithPaidAmount.errors().get(0).field());
    }

    @Test
    @DisplayName("validates payment-status update payload for UNPAID, PARTIALLY_PAID and PAID")
    void updatePaymentValidation() {
        assertTrue(FuelPurchaseValidators.UPDATE_PAYMENT.validate(
                new FuelPurchaseRequests.UpdatePaymentStatus("PAID", null, "UTR-9001")).isValid());
        assertTrue(FuelPurchaseValidators.UPDATE_PAYMENT.validate(
                new FuelPurchaseRequests.UpdatePaymentStatus("PARTIALLY_PAID", new BigDecimal("50000.00"), "CHQ-1")).isValid());

        assertTrue(FuelPurchaseValidators.UPDATE_PAYMENT.validate(
                new FuelPurchaseRequests.UpdatePaymentStatus("UNKNOWN", null, null)).errors()
                .stream().anyMatch(e -> e.field().equals("paymentStatus")));
        assertTrue(FuelPurchaseValidators.UPDATE_PAYMENT.validate(
                new FuelPurchaseRequests.UpdatePaymentStatus("PARTIALLY_PAID", BigDecimal.ZERO, null)).errors()
                .stream().anyMatch(e -> e.field().equals("paidAmount")));
        assertTrue(FuelPurchaseValidators.UPDATE_PAYMENT.validate(
                new FuelPurchaseRequests.UpdatePaymentStatus("UNPAID", new BigDecimal("10.00"), null)).errors()
                .stream().anyMatch(e -> e.field().equals("paidAmount")));
    }
}
