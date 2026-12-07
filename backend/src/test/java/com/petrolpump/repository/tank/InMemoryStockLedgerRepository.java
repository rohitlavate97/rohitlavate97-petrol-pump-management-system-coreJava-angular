package com.petrolpump.repository.tank;

import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Test fake; newest first like the default sort. */
public final class InMemoryStockLedgerRepository implements StockLedgerRepository {

    private final List<StockMovement> rows = new ArrayList<>();

    @Override
    public synchronized long append(long tankId, StockMovementType type, BigDecimal signedQuantity, BigDecimal balanceAfter,
                                    String reason, Long createdBy, Instant at) {
        long id = rows.size() + 1L;
        rows.add(new StockMovement(id, tankId, type, signedQuantity, balanceAfter, reason, createdBy, at));
        return id;
    }

    @Override
    public synchronized Page<StockMovement> findByTank(long tankId, PageRequest request) {
        List<StockMovement> matching = rows.stream().filter(row -> row.tankId() == tankId)
                .sorted(Comparator.comparing(StockMovement::createdAt).thenComparing(StockMovement::id).reversed())
                .toList();
        return new Page<>(matching.stream().skip(request.offset()).limit(request.size()).toList(), request, matching.size());
    }

    public synchronized List<StockMovement> all() {
        return List.copyOf(rows);
    }
}
