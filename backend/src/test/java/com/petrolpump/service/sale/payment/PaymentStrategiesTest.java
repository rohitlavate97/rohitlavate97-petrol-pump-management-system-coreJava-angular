package com.petrolpump.service.sale.payment;

import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.entity.Payment;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.exception.PaymentMismatchException;
import com.petrolpump.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentStrategiesTest {

    private static final Instant PAID_AT = Instant.parse("2026-12-08T04:30:00Z");
    private final PaymentStrategies strategies = PaymentStrategies.defaults();

    @Test
    @DisplayName("builds valid split payments across CASH, UPI and CARD and formats tender lines polymorphically")
    void splitPaymentsAndFormatting() {
        List<Payment> payments = strategies.buildAndVerify(List.of(
                new SaleRequests.PaymentInput("CASH", new BigDecimal("500.00"), null),
                new SaleRequests.PaymentInput("UPI", new BigDecimal("350.00"), "UTR123456"),
                new SaleRequests.PaymentInput("CARD", new BigDecimal("205.00"), "RRN-9988")),
                new BigDecimal("1055.00"), PAID_AT);

        assertEquals(3, payments.size());
        assertTrue(strategies.forMethod(PaymentMethod.CASH).formatReceiptLine(payments.get(0)).contains("CASH"));
        assertTrue(strategies.forMethod(PaymentMethod.UPI).formatReceiptLine(payments.get(1)).contains("UTR123456"));
        assertTrue(strategies.forMethod(PaymentMethod.CARD).formatReceiptLine(payments.get(2)).contains("RRN-9988"));
    }

    @Test
    @DisplayName("rejects missing UPI/CARD references (422) and total mismatch (422 PAYMENT_MISMATCH)")
    void failures() {
        ValidationException refError = assertThrows(ValidationException.class, () -> strategies.buildAndVerify(List.of(
                new SaleRequests.PaymentInput("UPI", new BigDecimal("500.00"), "  "),
                new SaleRequests.PaymentInput("CARD", new BigDecimal("500.00"), "12")),
                new BigDecimal("1000.00"), PAID_AT));
        assertEquals(2, refError.fieldErrors().size());
        assertEquals("payments[0].referenceNumber", refError.fieldErrors().get(0).field());
        assertEquals("payments[1].referenceNumber", refError.fieldErrors().get(1).field());

        PaymentMismatchException mismatch = assertThrows(PaymentMismatchException.class, () -> strategies.buildAndVerify(List.of(
                new SaleRequests.PaymentInput("CASH", new BigDecimal("999.99"), null)),
                new BigDecimal("1000.00"), PAID_AT));
        assertEquals(422, mismatch.status());
        assertEquals("PAYMENT_MISMATCH", mismatch.errorCode());
    }
}
