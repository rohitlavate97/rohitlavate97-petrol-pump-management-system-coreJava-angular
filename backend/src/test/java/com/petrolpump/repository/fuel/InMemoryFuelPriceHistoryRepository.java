package com.petrolpump.repository.fuel;

import com.petrolpump.entity.FuelPriceChange;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Test fake; pages newest first, like the default sort. */
public final class InMemoryFuelPriceHistoryRepository implements FuelPriceHistoryRepository {

    private final List<FuelPriceChange> rows = new ArrayList<>();

    @Override
    public synchronized void append(long fuelCategoryId, BigDecimal oldPrice, BigDecimal newPrice, Instant effectiveFrom,
                                    Long changedBy, String reason) {
        rows.add(new FuelPriceChange(rows.size() + 1L, fuelCategoryId, oldPrice, newPrice, effectiveFrom, changedBy, reason));
    }

    @Override
    public synchronized Page<FuelPriceChange> findByCategory(long fuelCategoryId, PageRequest request) {
        List<FuelPriceChange> matching = rows.stream()
                .filter(row -> row.fuelCategoryId() == fuelCategoryId)
                .sorted(Comparator.comparing(FuelPriceChange::effectiveFrom).thenComparing(FuelPriceChange::id).reversed())
                .toList();
        List<FuelPriceChange> content = matching.stream().skip(request.offset()).limit(request.size()).toList();
        return new Page<>(content, request, matching.size());
    }

    public synchronized List<FuelPriceChange> all() {
        return List.copyOf(rows);
    }
}
