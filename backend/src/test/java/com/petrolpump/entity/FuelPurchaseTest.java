package com.petrolpump.entity;

import com.petrolpump.enums.PaymentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FuelPurchaseTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);
    private static final Instant RECEIVED = Instant.parse("2026-12-07T08:00:00Z");

    @Test
    @DisplayName("normalizes invoice number, computes taxable/tax/total accurately, and initializes payment invariants")
    void invoiceTotalsAndInitialPayment() {
        FuelPurchase purchase = new FuelPurchase(10L, 5L, 1L, 3L, " inv-2026-01 ", DAY,
                new BigDecimal("5000"), new BigDecimal("95.50"), new BigDecimal("18.00"),
                null, null, null, "  Morning delivery ", RECEIVED, 7L);

        assertEquals("INV-2026-01", purchase.invoiceNumber());
        assertEquals(new BigDecimal("477500.00"), purchase.taxableAmount());
        assertEquals(new BigDecimal("85950.00"), purchase.taxAmount());
        assertEquals(new BigDecimal("563450.00"), purchase.totalAmount());
        assertEquals(PaymentStatus.UNPAID, purchase.paymentStatus());
        assertEquals(new BigDecimal("0.00"), purchase.paidAmount());
        assertNull(purchase.paidAt());
        assertEquals("Morning delivery", purchase.notes());

        FuelPurchase prePaid = new FuelPurchase(10L, null, 1L, 3L, "INV-2026-02", DAY,
                new BigDecimal("1000"), new BigDecimal("90"), BigDecimal.ZERO,
                PaymentStatus.PAID, null, "NEFT-88", null, RECEIVED, 7L);
        assertEquals(PaymentStatus.PAID, prePaid.paymentStatus());
        assertEquals(new BigDecimal("90000.00"), prePaid.paidAmount());
        assertEquals(RECEIVED, prePaid.paidAt());
        assertEquals("NEFT-88", prePaid.paymentReference());
    }

    @Test
    @DisplayName("enforces payment status transitions and amount/scale invariants")
    void paymentTransitionsAndInvariants() {
        FuelPurchase purchase = new FuelPurchase(10L, null, 1L, 3L, "INV-99", DAY,
                new BigDecimal("1000"), new BigDecimal("100"), null,
                PaymentStatus.UNPAID, BigDecimal.ZERO, null, null, RECEIVED, 7L);

        Instant partialTime = RECEIVED.plusSeconds(3600);
        purchase.updatePayment(PaymentStatus.PARTIALLY_PAID, new BigDecimal("40000.00"), "RTGS-1", partialTime, 8L);
        assertEquals(PaymentStatus.PARTIALLY_PAID, purchase.paymentStatus());
        assertEquals(new BigDecimal("40000.00"), purchase.paidAmount());
        assertEquals(partialTime, purchase.paidAt());
        assertEquals(8L, purchase.updatedBy());

        assertThrows(IllegalStateException.class,
                () -> purchase.updatePayment(PaymentStatus.UNPAID, BigDecimal.ZERO, null, partialTime, 8L));
        assertThrows(IllegalArgumentException.class,
                () -> purchase.updatePayment(PaymentStatus.PARTIALLY_PAID, new BigDecimal("100000.00"), null, partialTime, 8L));
        assertThrows(IllegalArgumentException.class,
                () -> purchase.updatePayment(PaymentStatus.PAID, new BigDecimal("99999.00"), null, partialTime, 8L));

        Instant settledTime = RECEIVED.plusSeconds(7200);
        purchase.updatePayment(PaymentStatus.PAID, null, "RTGS-2", settledTime, 9L);
        assertEquals(PaymentStatus.PAID, purchase.paymentStatus());
        assertEquals(new BigDecimal("100000.00"), purchase.paidAmount());
        assertEquals(settledTime, purchase.paidAt());

        assertThrows(IllegalStateException.class,
                () -> purchase.updatePayment(PaymentStatus.PARTIALLY_PAID, new BigDecimal("50000"), null, settledTime, 9L));

        // Invalid quantity scale / blank invoice rejected at domain boundary
        assertThrows(IllegalArgumentException.class, () -> new FuelPurchase(10L, null, 1L, 3L, "   ", DAY,
                new BigDecimal("1000"), new BigDecimal("100"), null, null, null, null, null, RECEIVED, 7L));
        assertThrows(IllegalArgumentException.class, () -> new FuelPurchase(10L, null, 1L, 3L, "INV-BAD", DAY,
                new BigDecimal("1000.1234"), new BigDecimal("100"), null, null, null, null, null, RECEIVED, 7L));
    }
}
