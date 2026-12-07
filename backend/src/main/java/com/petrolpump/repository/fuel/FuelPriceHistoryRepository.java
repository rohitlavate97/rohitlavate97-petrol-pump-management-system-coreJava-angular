package com.petrolpump.repository.fuel;

import com.petrolpump.entity.FuelPriceChange;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.math.BigDecimal;
import java.time.Instant;

/** Append-only price history. */
public interface FuelPriceHistoryRepository {

    /** Newest first by default. */
    SortFields SORT_FIELDS = SortFields.builder()
            .allow("effectiveFrom", "effective_from")
            .defaultSort(Sort.by(Sort.Order.desc("effectiveFrom")))
            .build();

    /**
     * @param oldPrice  {@code null} for the price set at creation
     * @param changedBy acting user, or {@code null}
     */
    void append(long fuelCategoryId, BigDecimal oldPrice, BigDecimal newPrice, Instant effectiveFrom, Long changedBy, String reason);

    Page<FuelPriceChange> findByCategory(long fuelCategoryId, PageRequest request);
}
