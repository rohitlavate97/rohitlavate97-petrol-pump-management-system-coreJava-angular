package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.FuelPurchase;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/** Persistence operations for {@link FuelPurchase} receipts and payment settlements. */
public interface FuelPurchaseRepository {

    SortFields SORT_FIELDS = SortFields.builder()
            .allow("invoiceDate", "invoice_date")
            .allow("receivedAt", "received_at")
            .allow("invoiceNumber", "invoice_number")
            .allow("totalAmount", "total_amount")
            .allow("createdAt", "created_at")
            .allow("id", "id")
            .defaultSort(Sort.by(Sort.Order.desc("invoiceDate"), Sort.Order.desc("id")))
            .build();

    FuelPurchase save(FuelPurchase purchase);

    Optional<FuelPurchase> findById(long id);

    /** Row-locks the purchase until the current transaction finishes. */
    Optional<FuelPurchase> findByIdForUpdate(long id);

    boolean existsBySupplierAndInvoice(long supplierId, String invoiceNumber);

    /** Cumulative quantity already received per fuel category for {@code purchaseOrderId}. */
    Map<Long, BigDecimal> sumReceivedByFuelForOrder(long purchaseOrderId);

    /** All filters optional; {@code from}/{@code to} filter {@code invoiceDate}, both inclusive. */
    Page<FuelPurchase> search(Long supplierId, Long purchaseOrderId, Long fuelCategoryId, Long tankId,
                              PaymentStatus paymentStatus, LocalDate from, LocalDate to, String term,
                              PageRequest request);
}
