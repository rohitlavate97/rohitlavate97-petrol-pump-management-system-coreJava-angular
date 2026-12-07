package com.petrolpump.service.sale.receipt;

import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.service.sale.payment.PaymentStrategies;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SaleReceiptFormatterTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Instant TIME = Instant.parse("2026-12-08T04:30:00Z");

    @Test
    @DisplayName("renders header, customer details, fuel lines, split payments and cancellation notice")
    void formatsCompletedAndCancelledReceipts() {
        SaleReceiptFormatter formatter = new SaleReceiptFormatter(PaymentStrategies.defaults());

        SaleResponse completed = new SaleResponse(1L, "SALE-2026-000001", "COMPLETED", TIME, LocalDate.of(2026, 12, 8),
                1L, "Morning", 10L, "Rohan", "9876543210", "MH12AB1234", 5L, new BigDecimal("1055.00"),
                List.of(new SaleResponse.ItemResponse(1L, 1, 2L, "D1-N1", 3L, "T1", 1L, "PETROL", "Petrol",
                        new BigDecimal("10.000"), new BigDecimal("105.50"), new BigDecimal("1055.00"))),
                List.of(
                        new SaleResponse.PaymentResponse(1L, 1, "CASH", new BigDecimal("500.00"), null, TIME),
                        new SaleResponse.PaymentResponse(2L, 2, "UPI", new BigDecimal("555.00"), "UTR-4455", TIME)),
                null, null, null, TIME, TIME);

        String completedText = formatter.format("Petrol Pump Management System", completed, "ravi", IST);
        assertTrue(completedText.contains("SALE-2026-000001"), completedText);
        assertTrue(completedText.contains("08-Dec-2026 10:00:00"), completedText);
        assertTrue(completedText.contains("Rohan"), completedText);
        assertTrue(completedText.contains("MH12AB1234"), completedText);
        assertTrue(completedText.contains("PETROL"), completedText);
        assertTrue(completedText.contains("1055.00"), completedText);
        assertTrue(completedText.contains("UPI (UTR-4455)"), completedText);

        SaleResponse cancelled = new SaleResponse(1L, "SALE-2026-000001", "CANCELLED", TIME, LocalDate.of(2026, 12, 8),
                1L, "Morning", null, null, null, null, 5L, new BigDecimal("1055.00"), completed.items(),
                completed.payments(), TIME.plusSeconds(120), 9L, "Pump meter jammed", TIME, TIME);
        String cancelledText = formatter.format("Petrol Pump Management System", cancelled, "ravi", IST);
        assertTrue(cancelledText.contains("*** CANCELLED RECEIPT ***"), cancelledText);
        assertTrue(cancelledText.contains("Pump meter jammed"), cancelledText);
    }
}
