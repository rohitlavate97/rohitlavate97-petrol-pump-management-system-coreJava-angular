package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.PurchaseOrderItem;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PurchaseOrderRepositoryTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 7);
    private static final Instant NOW = Instant.parse("2026-12-07T06:00:00Z");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, PurchaseOrderRepository.SORT_FIELDS.defaultSort());

    private final InMemoryPurchaseOrderRepository repo = new InMemoryPurchaseOrderRepository(Clock.systemUTC());

    @Test
    @DisplayName("saves header with assigned item ids, enforces unique poNumber, and updates drafts")
    void saveAndUpdateDraft() {
        String num = repo.nextPoNumber(DAY);
        PurchaseOrder saved = repo.save(new PurchaseOrder(num, 1L, DAY, DAY.plusDays(1), null, 7L,
                List.of(PurchaseOrderItem.of(1, 1L, new BigDecimal("4000"), new BigDecimal("90"), new BigDecimal("5")))));

        assertNotNull(saved.id());
        assertNotNull(saved.items().get(0).id());
        assertEquals("purchase_orders_po_number_key", assertThrows(DataIntegrityViolationException.class,
                () -> repo.save(new PurchaseOrder(num, 1L, DAY, null, null, 7L,
                        List.of(PurchaseOrderItem.of(1, 1L, new BigDecimal("1000"), new BigDecimal("90"), null))))).constraint());

        saved.updateDraft(2L, DAY, DAY.plusDays(3), "Updated",
                List.of(PurchaseOrderItem.of(1, 2L, new BigDecimal("5000"), new BigDecimal("85"), BigDecimal.ZERO)));
        PurchaseOrder updated = repo.save(saved);

        assertEquals(2L, updated.supplierId());
        assertEquals(new BigDecimal("425000.00"), updated.totalAmount());
    }

    @Test
    @DisplayName("search filters by supplier, status, orderDate range and PO number term")
    void search() {
        PurchaseOrder p1 = repo.save(new PurchaseOrder("PO-2026-0010", 1L, DAY.minusDays(2), null, null, 7L,
                List.of(PurchaseOrderItem.of(1, 1L, new BigDecimal("1000"), new BigDecimal("95"), null))));
        PurchaseOrder p2 = new PurchaseOrder("PO-2026-0011", 2L, DAY, null, null, 7L,
                List.of(PurchaseOrderItem.of(1, 1L, new BigDecimal("2000"), new BigDecimal("95"), null)));
        p2.submit(NOW);
        p2 = repo.save(p2);

        assertEquals(List.of(p2.id(), p1.id()), repo.search(null, null, null, null, null, DEFAULT)
                .content().stream().map(PurchaseOrder::id).toList());
        assertEquals(List.of(p2.id()), repo.search(2L, PurchaseOrderStatus.SUBMITTED, DAY, DAY, "0011", DEFAULT)
                .content().stream().map(PurchaseOrder::id).toList());
    }
}
