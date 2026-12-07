package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.time.LocalDate;
import java.util.Optional;

/** One-to-many persistence for {@link PurchaseOrder} and its line items. */
public interface PurchaseOrderRepository {

    SortFields SORT_FIELDS = SortFields.builder()
            .allow("orderDate", "order_date")
            .allow("poNumber", "po_number")
            .allow("totalAmount", "total_amount")
            .allow("createdAt", "created_at")
            .allow("id", "id")
            .defaultSort(Sort.by(Sort.Order.desc("orderDate"), Sort.Order.desc("id")))
            .build();

    /** Generates the next unique PO number for {@code orderDate}'s year. */
    String nextPoNumber(LocalDate orderDate);

    /** Persists the order header and its items atomically, returning the saved order with item ids. */
    PurchaseOrder save(PurchaseOrder order);

    Optional<PurchaseOrder> findById(long id);

    /** Row-locks the purchase order header until the transaction ends and returns it with items. */
    Optional<PurchaseOrder> findByIdForUpdate(long id);

    boolean existsByPoNumber(String poNumber, Long excludingId);

    /** All filters optional; {@code from}/{@code to} filter {@code orderDate}, both inclusive. */
    Page<PurchaseOrder> search(Long supplierId, PurchaseOrderStatus status, LocalDate from, LocalDate to, String term,
                               PageRequest request);
}
