package com.petrolpump.repository.sale;

import com.petrolpump.entity.Sale;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Aggregate persistence, search, summaries and meter reconciliation queries for {@link Sale}. */
public interface SaleRepository {

    SortFields SORT_FIELDS = SortFields.builder()
            .allow("saleTime", "s.sale_time")
            .allow("saleNumber", "s.sale_number")
            .allow("totalAmount", "s.total_amount")
            .allow("createdAt", "s.created_at")
            .allow("id", "s.id")
            .defaultSort(Sort.by(Sort.Order.desc("saleTime"), Sort.Order.desc("id")))
            .build();

    /** Key tying completed sales back to a nozzle's shift meter reading. */
    record NozzleShiftKey(long nozzleId, LocalDate businessDate, long shiftId) {
    }

    /** Per-fuel volume and revenue aggregate for one business day. */
    record FuelTotal(long fuelCategoryId, BigDecimal litres, BigDecimal amount) {
    }

    /** Per-tender count and amount aggregate for one business day. */
    record PaymentTotal(PaymentMethod method, long paymentCount, BigDecimal amount) {
    }

    /** Raw database summary of sales for one business day. */
    record DailySummary(LocalDate date, long completedCount, long cancelledCount, BigDecimal totalLitres,
                        BigDecimal totalAmount, List<FuelTotal> byFuel, List<PaymentTotal> byPaymentMethod) {
    }

    String nextSaleNumber(LocalDate businessDate);

    Sale save(Sale sale);

    Optional<Sale> findById(long id);

    Optional<Sale> findByIdForUpdate(long id);

    Optional<Sale> findByIdempotencyKey(String idempotencyKey);

    /** All filters optional; {@code from}/{@code to} filter {@code businessDate} inclusively. */
    Page<Sale> search(Long createdBy, Long customerId, Long shiftId, Long fuelCategoryId, SaleStatus status,
                      LocalDate from, LocalDate to, String term, PageRequest request);

    DailySummary summarizeDaily(LocalDate businessDate);

    /** Completed litres sold per (nozzle, businessDate, shift) for discrepancy reconciliation. */
    Map<NozzleShiftKey, BigDecimal> sumCompletedLitresByNozzleShift(Collection<NozzleShiftKey> keys);

    /** Whether any sale line references this fuel category (Phase 13A delete protection). */
    boolean existsItemForFuelCategory(long fuelCategoryId);
}
