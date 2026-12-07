package com.petrolpump.repository.tank;

import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.math.BigDecimal;
import java.time.Instant;

/** The append-only stock ledger ({@code fuel_stock_transactions}). */
public interface StockLedgerRepository {

    SortFields SORT_FIELDS = SortFields.builder()
            .allow("createdAt", "created_at")
            .defaultSort(Sort.by(Sort.Order.desc("createdAt")))
            .build();

    /**
     * Appends a movement. Call in the same transaction that changed the tank's stock.
     *
     * @return the new row's id
     */
    long append(long tankId, StockMovementType type, BigDecimal signedQuantity, BigDecimal balanceAfter, String reason,
                Long createdBy, Instant at);

    /** Newest first by default. */
    Page<StockMovement> findByTank(long tankId, PageRequest request);
}
