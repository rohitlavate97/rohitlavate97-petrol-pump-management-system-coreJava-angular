package com.petrolpump.entity;

import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.enums.SaleStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SaleTest {

    private static final Instant NOW = Instant.parse("2026-12-08T04:30:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);

    @Test
    @DisplayName("computes line amounts with HALF_UP rounding, aggregates total, and accepts matching split payments")
    void totalsSplitPaymentsAndCancel() {
        SaleItem petrol = SaleItem.of(1, 10L, 1L, 1L, new BigDecimal("10.000"), new BigDecimal("105.50"));
        SaleItem diesel = SaleItem.of(2, 11L, 2L, 2L, new BigDecimal("5.555"), new BigDecimal("92.35"));
        // 1055.00 + 513.00 = 1568.00 (5.555 * 92.35 = 513.00425 -> 513.00)
        assertEquals(new BigDecimal("1055.00"), petrol.lineAmount());
        assertEquals(new BigDecimal("513.00"), diesel.lineAmount());

        Sale sale = new Sale(" sale-2026-000001 ", "idem-1", "hash-1", NOW, DAY, null, null, 1L, 5L,
                List.of(petrol, diesel),
                List.of(
                        Payment.of(1, PaymentMethod.CASH, new BigDecimal("1000.00"), null, NOW),
                        Payment.of(2, PaymentMethod.UPI, new BigDecimal("568.00"), "UTR-1234", NOW)));

        assertEquals("SALE-2026-000001", sale.saleNumber());
        assertEquals(new BigDecimal("1568.00"), sale.totalAmount());
        assertEquals(SaleStatus.COMPLETED, sale.status());

        sale.cancel(NOW.plusSeconds(60), 9L, "  Wrong nozzle selected  ");
        assertEquals(SaleStatus.CANCELLED, sale.status());
        assertEquals("Wrong nozzle selected", sale.cancellationReason());
        assertEquals(9L, sale.cancelledBy());
        assertThrows(IllegalStateException.class, () -> sale.cancel(NOW, 9L, "Cancel again"));
    }

    @Test
    @DisplayName("rejects payment mismatches, duplicate nozzles, missing UPI/CARD references, and short cancel reasons")
    void invariants() {
        SaleItem item1 = SaleItem.of(1, 10L, 1L, 1L, new BigDecimal("10"), new BigDecimal("100.00"));
        SaleItem dupNozzle = SaleItem.of(2, 10L, 1L, 1L, new BigDecimal("5"), new BigDecimal("100.00"));
        Payment cash = Payment.of(1, PaymentMethod.CASH, new BigDecimal("1000.00"), null, NOW);
        Payment shortCash = Payment.of(1, PaymentMethod.CASH, new BigDecimal("999.99"), null, NOW);

        assertThrows(IllegalArgumentException.class,
                () -> new Sale("S-1", null, null, NOW, DAY, null, null, 1L, 5L, List.of(), List.of(cash)));
        assertThrows(IllegalArgumentException.class,
                () -> new Sale("S-1", null, null, NOW, DAY, null, null, 1L, 5L, List.of(item1, dupNozzle), List.of(cash)));
        assertThrows(IllegalArgumentException.class,
                () -> new Sale("S-1", null, null, NOW, DAY, null, null, 1L, 5L, List.of(item1), List.of(shortCash)));
        assertThrows(IllegalArgumentException.class,
                () -> Payment.of(1, PaymentMethod.UPI, new BigDecimal("100.00"), "  ", NOW));
        assertThrows(IllegalArgumentException.class,
                () -> Payment.of(1, PaymentMethod.CARD, new BigDecimal("100.00"), null, NOW));

        Sale sale = new Sale("S-1", null, null, NOW, DAY, null, null, 1L, 5L, List.of(item1), List.of(cash));
        assertThrows(IllegalArgumentException.class, () -> sale.cancel(NOW, 9L, "no"));
    }
}
