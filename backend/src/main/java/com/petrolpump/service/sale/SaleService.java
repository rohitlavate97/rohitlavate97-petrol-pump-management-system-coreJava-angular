package com.petrolpump.service.sale;

import com.petrolpump.dto.sale.DailySalesSummaryResponse;
import com.petrolpump.dto.sale.SaleReceiptResponse;
import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.time.LocalDate;

/** Recording fuel sales, split payments, receipts, cancellations and daily summaries. */
public interface SaleService {

    /**
     * Outcome of {@code POST /sales}: {@code replayed=true} indicates an existing sale was returned
     * because the same {@code Idempotency-Key} and matching payload were submitted earlier.
     */
    record RecordOutcome(SaleResponse sale, boolean replayed) {
    }

    /**
     * Records a multi-nozzle fuel sale atomically, deducting tank stock under row locks and storing
     * transaction-time prices and split payments.
     *
     * @param idempotencyKey optional {@code Idempotency-Key} header preventing duplicate billing on retries
     * @throws com.petrolpump.exception.ValidationException        (422) unknown nozzle/customer/shift or duplicate nozzle
     * @throws com.petrolpump.exception.PaymentMismatchException   (422) PAYMENT_MISMATCH if split payments != total
     * @throws com.petrolpump.exception.BusinessRuleException      (409) INSUFFICIENT_STOCK, NOZZLE_NOT_IN_SERVICE,
     *                                                             FUEL_CATEGORY_INACTIVE, IDEMPOTENCY_KEY_REUSE
     */
    RecordOutcome record(AuthenticatedUser actor, String idempotencyKey, SaleRequests.Create request,
                         RequestMetadata metadata);

    /** Returns sale details; callers without {@code SALE_READ_ALL} may only view their own sales (403). */
    SaleResponse get(AuthenticatedUser actor, long id);

    /** Returns formatted POS receipt details (`StringBuilder` layout); scoped identically to {@link #get}. */
    SaleReceiptResponse receipt(AuthenticatedUser actor, long id);

    /** All filters optional; {@code from}/{@code to} filter {@code businessDate} inclusively. */
    Page<SaleResponse> search(AuthenticatedUser actor, Long customerId, Long shiftId, Long fuelCategoryId,
                              SaleStatus status, LocalDate from, LocalDate to, String term, PageRequest request);

    /**
     * Cancels a completed sale once, returning each item's fuel back into its tank under row locks
     * and recording a {@code SALE_REVERSAL} stock ledger movement.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown sale
     * @throws com.petrolpump.exception.BusinessRuleException     (409) INVALID_STATUS_TRANSITION, CAPACITY_EXCEEDED
     */
    SaleResponse cancel(AuthenticatedUser actor, long id, SaleRequests.Cancel request, RequestMetadata metadata);

    /** Aggregates completed/cancelled counts, volumes and tender totals for {@code date} (today when null). */
    DailySalesSummaryResponse dailySummary(LocalDate date);
}
