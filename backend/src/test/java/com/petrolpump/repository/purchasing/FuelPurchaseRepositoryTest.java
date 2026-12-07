package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.FuelPurchase;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelPurchaseRepositoryTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);
    private static final Instant NOW = Instant.parse("2026-12-07T08:00:00Z");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, FuelPurchaseRepository.SORT_FIELDS.defaultSort());

    private final InMemoryFuelPurchaseRepository repo = new InMemoryFuelPurchaseRepository(Clock.systemUTC());

    @Test
    @DisplayName("enforces per-supplier unique invoice number, aggregates PO receipts, and updates payment status")
    void saveUniqueAggregateAndSearch() {
        FuelPurchase p1 = repo.save(new FuelPurchase(1L, 50L, 1L, 3L, "inv-001", DAY.minusDays(1),
                new BigDecimal("2000.000"), new BigDecimal("95.00"), new BigDecimal("18.00"),
                PaymentStatus.UNPAID, null, null, null, NOW.minusSeconds(3600), 7L));
        assertNotNull(p1.id());
        assertTrue(repo.existsBySupplierAndInvoice(1L, " INV-001 "));

        assertEquals("fuel_purchases_supplier_invoice_key", assertThrows(DataIntegrityViolationException.class,
                () -> repo.save(new FuelPurchase(1L, 50L, 1L, 3L, "INV-001", DAY,
                        new BigDecimal("500"), new BigDecimal("95"), null,
                        null, null, null, null, NOW, 7L))).constraint());

        // Different supplier may reuse the same invoice number
        FuelPurchase p2 = repo.save(new FuelPurchase(2L, null, 2L, 4L, "INV-001", DAY,
                new BigDecimal("3000"), new BigDecimal("88.00"), BigDecimal.ZERO,
                PaymentStatus.PAID, null, "CHQ-42", null, NOW, 7L));
        FuelPurchase p3 = repo.save(new FuelPurchase(1L, 50L, 1L, 3L, "INV-002", DAY,
                new BigDecimal("1500.500"), new BigDecimal("95.00"), new BigDecimal("18.00"),
                PaymentStatus.UNPAID, null, null, null, NOW, 7L));

        assertEquals(Map.of(1L, new BigDecimal("3500.500")), repo.sumReceivedByFuelForOrder(50L));

        p1.updatePayment(PaymentStatus.PARTIALLY_PAID, new BigDecimal("100000.00"), "UTR-1", NOW, 8L);
        FuelPurchase updated = repo.save(p1);
        assertEquals(PaymentStatus.PARTIALLY_PAID, updated.paymentStatus());
        assertEquals(new BigDecimal("100000.00"), updated.paidAmount());

        assertEquals(List.of(p3.id(), p2.id(), p1.id()),
                repo.search(null, null, null, null, null, null, null, null, DEFAULT)
                        .content().stream().map(FuelPurchase::id).toList());
        assertEquals(List.of(p3.id()),
                repo.search(1L, 50L, 1L, 3L, PaymentStatus.UNPAID, DAY, DAY, "002", DEFAULT)
                        .content().stream().map(FuelPurchase::id).toList());
    }
}
