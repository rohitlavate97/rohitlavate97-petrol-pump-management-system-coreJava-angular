package com.petrolpump.repository.sale;

import com.petrolpump.entity.Customer;
import com.petrolpump.entity.Payment;
import com.petrolpump.entity.Sale;
import com.petrolpump.entity.SaleItem;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.enums.SaleStatus;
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

class SaleRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-08T04:30:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);
    private static final PageRequest DEFAULT = new PageRequest(0, 20, SaleRepository.SORT_FIELDS.defaultSort());

    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository(Clock.systemUTC());
    private final InMemorySaleRepository sales = new InMemorySaleRepository(Clock.systemUTC()).withCustomers(customers);

    @Test
    @DisplayName("enforces unique saleNumber/idempotencyKey, searches by filters/customer term, summarizes day and sums shift litres")
    void persistenceSearchSummaryAndReconciliation() {
        Customer cust = customers.save(new Customer(null, "Asha Patil", "9876543210", null, "MH12AB1234"));
        assertEquals("customers_phone_key", assertThrows(DataIntegrityViolationException.class,
                () -> customers.save(new Customer(null, "Other", "9876543210", null, null))).constraint());

        Sale s1 = sales.save(new Sale(sales.nextSaleNumber(DAY), "idem-1", "hash-1", NOW, DAY, cust.id(), null, 1L, 5L,
                List.of(SaleItem.of(1, 10L, 1L, 1L, new BigDecimal("10.000"), new BigDecimal("100.00"))),
                List.of(
                        Payment.of(1, PaymentMethod.CASH, new BigDecimal("600.00"), null, NOW),
                        Payment.of(2, PaymentMethod.UPI, new BigDecimal("400.00"), "UTR-1", NOW))));
        assertNotNull(s1.id());
        assertNotNull(s1.items().get(0).id());
        assertNotNull(s1.payments().get(0).id());
        assertTrue(sales.existsItemForFuelCategory(1L));

        assertEquals("sales_idempotency_key", assertThrows(DataIntegrityViolationException.class,
                () -> sales.save(new Sale(sales.nextSaleNumber(DAY), "idem-1", "hash-1", NOW, DAY, null, null, 1L, 5L,
                        List.of(SaleItem.of(1, 10L, 1L, 1L, new BigDecimal("5.000"), new BigDecimal("100.00"))),
                        List.of(Payment.of(1, PaymentMethod.CASH, new BigDecimal("500.00"), null, NOW))))).constraint());

        Sale s2 = sales.save(new Sale(sales.nextSaleNumber(DAY), "idem-2", "hash-2", NOW.plusSeconds(60), DAY, null, null, 1L, 6L,
                List.of(SaleItem.of(1, 11L, 2L, 2L, new BigDecimal("20.000"), new BigDecimal("90.00"))),
                List.of(Payment.of(1, PaymentMethod.CARD, new BigDecimal("1800.00"), "RRN-9", NOW.plusSeconds(60)))));

        // Cancelled sale should be excluded from daily summary totals and shift recorded-sales sum
        Sale s3 = sales.save(new Sale(sales.nextSaleNumber(DAY), null, null, NOW.plusSeconds(120), DAY, null, null, 1L, 5L,
                List.of(SaleItem.of(1, 10L, 1L, 1L, new BigDecimal("15.000"), new BigDecimal("100.00"))),
                List.of(Payment.of(1, PaymentMethod.CASH, new BigDecimal("1500.00"), null, NOW.plusSeconds(120)))));
        s3.cancel(NOW.plusSeconds(180), 1L, "Cancelled mistake");
        sales.save(s3);

        // Search by customer vehicle number + fuel category + createdBy
        assertEquals(List.of(s1.id()),
                sales.search(5L, cust.id(), 1L, 1L, SaleStatus.COMPLETED, DAY, DAY, "MH12", DEFAULT)
                        .content().stream().map(Sale::id).toList());
        assertEquals(3, sales.search(null, null, null, null, null, DAY, DAY, null, DEFAULT).totalElements());

        SaleRepository.DailySummary summary = sales.summarizeDaily(DAY);
        assertEquals(2L, summary.completedCount());
        assertEquals(1L, summary.cancelledCount());
        assertEquals(new BigDecimal("30.000"), summary.totalLitres());
        assertEquals(new BigDecimal("2800.00"), summary.totalAmount());
        assertEquals(3, summary.byPaymentMethod().size());

        SaleRepository.NozzleShiftKey n10Key = new SaleRepository.NozzleShiftKey(10L, DAY, 1L);
        SaleRepository.NozzleShiftKey n11Key = new SaleRepository.NozzleShiftKey(11L, DAY, 1L);
        assertEquals(Map.of(n10Key, new BigDecimal("10.000"), n11Key, new BigDecimal("20.000")),
                sales.sumCompletedLitresByNozzleShift(List.of(n10Key, n11Key)));
    }
}
