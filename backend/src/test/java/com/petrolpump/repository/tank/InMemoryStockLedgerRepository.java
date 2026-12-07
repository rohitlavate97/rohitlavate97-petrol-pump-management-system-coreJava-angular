package com.petrolpump.repository.tank;

import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Test fake of the stock ledger with the same filter semantics as the SQL. */
public final class InMemoryStockLedgerRepository implements StockLedgerRepository {

    private final List<StockMovement> rows = new ArrayList<>();

    @Override
    public synchronized long append(long tankId, StockMovementType type, BigDecimal signedQuantity, BigDecimal balanceAfter,
                                    String reason, String referenceType, Long referenceId, Long createdBy, Instant at) {
        long id = rows.size() + 1L;
        rows.add(new StockMovement(id, tankId, type, signedQuantity, balanceAfter, reason, referenceType, referenceId,
                createdBy, at));
        return id;
    }

    /** Honours the direction of the first sort order (createdAt or id); the id breaks ties in the same direction. */
    @Override
    public synchronized Page<StockMovement> search(long tankId, Instant from, Instant to, StockMovementType type,
                                                   PageRequest request) {
        Comparator<StockMovement> order = Comparator.comparing(StockMovement::createdAt).thenComparing(StockMovement::id);
        boolean ascending = !request.sort().orders().isEmpty()
                && request.sort().orders().get(0).direction() == Sort.Direction.ASC;
        List<StockMovement> matching = rows.stream()
                .filter(row -> row.tankId() == tankId)
                .filter(row -> from == null || !row.createdAt().isBefore(from))
                .filter(row -> to == null || row.createdAt().isBefore(to))
                .filter(row -> type == null || row.type() == type)
                .sorted(ascending ? order : order.reversed())
                .toList();
        return new Page<>(matching.stream().skip(request.offset()).limit(request.size()).toList(), request, matching.size());
    }

    @Override
    public synchronized Optional<StockMovement> findById(long tankId, long movementId) {
        return rows.stream().filter(row -> row.id() == movementId && row.tankId() == tankId).findFirst();
    }

    public synchronized List<StockMovement> all() {
        return List.copyOf(rows);
    }
}
