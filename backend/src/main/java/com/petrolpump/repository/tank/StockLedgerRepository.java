package com.petrolpump.repository.tank;

import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/** The append-only stock ledger ({@code fuel_stock_transactions}). */
public interface StockLedgerRepository {

    /**
     * Newest first by default. The id breaks ties: rows of one tank are written under its row lock,
     * so the id order is the order in which the stock changed, even within the same millisecond.
     */
    SortFields SORT_FIELDS = SortFields.builder()
            .allow("createdAt", "created_at")
            .allow("id", "id")
            .defaultSort(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))
            .build();

    /**
     * Appends a movement linked to a source record (purchase, sale, etc.). Call in the same
     * transaction that changed the tank's stock.
     *
     * @return the new row's id
     */
    long append(long tankId, StockMovementType type, BigDecimal signedQuantity, BigDecimal balanceAfter, String reason,
                String referenceType, Long referenceId, Long createdBy, Instant at);

    /** Convenience overload without a source reference (opening stock, manual dip adjustments). */
    default long append(long tankId, StockMovementType type, BigDecimal signedQuantity, BigDecimal balanceAfter,
                        String reason, Long createdBy, Instant at) {
        return append(tankId, type, signedQuantity, balanceAfter, reason, null, null, createdBy, at);
    }

    /**
     * A tank's movements, optionally within {@code [from, to)} and of one type.
     *
     * @param from inclusive lower bound, or {@code null}
     * @param to   exclusive upper bound, or {@code null}
     * @param type only this type, or {@code null} for all
     */
    Page<StockMovement> search(long tankId, Instant from, Instant to, StockMovementType type, PageRequest request);

    /** One movement, only if it belongs to the tank. */
    Optional<StockMovement> findById(long tankId, long movementId);

    /** All movements of a tank, newest first by default. */
    default Page<StockMovement> findByTank(long tankId, PageRequest request) {
        return search(tankId, null, null, null, request);
    }
}
