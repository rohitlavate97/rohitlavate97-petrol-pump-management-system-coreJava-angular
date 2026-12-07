package com.petrolpump.entity;

import com.petrolpump.enums.PurchaseOrderStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PurchaseOrderTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);
    private static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");

    @Test
    @DisplayName("computes item taxable, tax and line total accurately and aggregates header totals")
    void totals() {
        PurchaseOrderItem petrol = PurchaseOrderItem.of(1, 1L, new BigDecimal("5000"), new BigDecimal("95.50"),
                new BigDecimal("18.00"));
        PurchaseOrderItem diesel = PurchaseOrderItem.of(2, 2L, new BigDecimal("10000"), new BigDecimal("85.00"),
                BigDecimal.ZERO);

        assertEquals(new BigDecimal("477500.00"), petrol.taxableAmount());
        assertEquals(new BigDecimal("85950.00"), petrol.taxAmount());
        assertEquals(new BigDecimal("563450.00"), petrol.lineTotal());

        PurchaseOrder po = new PurchaseOrder(" po-2026-0001 ", 10L, DAY, DAY.plusDays(2), "  Morning tanker ", 7L,
                List.of(petrol, diesel));

        assertEquals("PO-2026-0001", po.poNumber());
        assertEquals(PurchaseOrderStatus.DRAFT, po.status());
        assertEquals(new BigDecimal("1327500.00"), po.taxableAmount());
        assertEquals(new BigDecimal("85950.00"), po.taxAmount());
        assertEquals(new BigDecimal("1413450.00"), po.totalAmount());
    }

    @Test
    @DisplayName("rejects duplicate fuel lines, bad dates, non-sequential line numbers and edits after submission")
    void invariantsAndLifecycle() {
        PurchaseOrderItem line1 = PurchaseOrderItem.of(1, 1L, new BigDecimal("1000"), new BigDecimal("90"), null);
        PurchaseOrderItem dupFuel = PurchaseOrderItem.of(2, 1L, new BigDecimal("1000"), new BigDecimal("90"), null);

        assertThrows(IllegalArgumentException.class,
                () -> new PurchaseOrder("PO-1", 1, DAY, DAY, null, 7, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new PurchaseOrder("PO-1", 1, DAY, DAY.minusDays(1), null, 7, List.of(line1)));
        assertThrows(IllegalArgumentException.class,
                () -> new PurchaseOrder("PO-1", 1, DAY, DAY, null, 7, List.of(line1, dupFuel)));
        assertThrows(IllegalArgumentException.class,
                () -> PurchaseOrderItem.of(1, 1L, new BigDecimal("1000.1234"), new BigDecimal("90"), null));

        PurchaseOrder po = new PurchaseOrder("PO-1", 1, DAY, DAY, null, 7, List.of(line1));
        assertThrows(IllegalStateException.class, () -> po.markReceived(false));
        po.submit(NOW);
        assertEquals(PurchaseOrderStatus.SUBMITTED, po.status());
        assertThrows(IllegalStateException.class, () -> po.updateDraft(1, DAY, DAY, null, List.of(line1)));
        assertThrows(IllegalStateException.class, () -> po.submit(NOW));

        po.markReceived(false);
        assertEquals(PurchaseOrderStatus.PARTIALLY_RECEIVED, po.status());
        po.markReceived(true);
        assertEquals(PurchaseOrderStatus.RECEIVED, po.status());
        assertThrows(IllegalStateException.class, () -> po.markReceived(true));
        assertThrows(IllegalStateException.class, () -> po.cancel(NOW.plusSeconds(60), "Late"));

        PurchaseOrder cancellable = new PurchaseOrder("PO-2", 1, DAY, DAY, null, 7, List.of(line1));
        cancellable.submit(NOW);
        cancellable.cancel(NOW.plusSeconds(60), "  Supplier delayed  ");
        assertEquals(PurchaseOrderStatus.CANCELLED, cancellable.status());
        assertEquals("Supplier delayed", cancellable.cancellationReason());
        assertThrows(IllegalStateException.class, () -> cancellable.cancel(NOW, "Again"));
    }
}
