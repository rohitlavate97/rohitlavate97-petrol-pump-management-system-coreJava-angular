package com.petrolpump.repository.tank;

import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link StockLedgerRepository}. */
public final class JdbcStockLedgerRepository implements StockLedgerRepository {

    private static final String COLUMNS = "id, tank_id, movement_type, quantity_litres, balance_after_litres, reason, "
            + "reference_type, reference_id, created_by, created_at";

    static final RowMapper<StockMovement> ROW = (rs, row) -> new StockMovement(
            rs.getLong("id"), rs.getLong("tank_id"), Columns.enumValue(rs, "movement_type", StockMovementType.class),
            Columns.decimal(rs, "quantity_litres"), Columns.decimal(rs, "balance_after_litres"), rs.getString("reason"),
            rs.getString("reference_type"), Columns.longOrNull(rs, "reference_id"),
            Columns.longOrNull(rs, "created_by"), Columns.instant(rs, "created_at"));

    private final JdbcTemplate jdbc;

    public JdbcStockLedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public long append(long tankId, StockMovementType type, BigDecimal signedQuantity, BigDecimal balanceAfter, String reason,
                       String referenceType, Long referenceId, Long createdBy, Instant at) {
        return jdbc.insertAndReturnId("""
                INSERT INTO fuel_stock_transactions (tank_id, movement_type, quantity_litres, balance_after_litres, reason,
                                                     reference_type, reference_id, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                tankId, type, signedQuantity, balanceAfter, reason, referenceType, referenceId, createdBy, at);
    }

    /** Served by the index on (tank_id, created_at DESC) - a range scan, also for the newest-first default. */
    @Override
    public Page<StockMovement> search(long tankId, Instant from, Instant to, StockMovementType type, PageRequest request) {
        StringBuilder where = new StringBuilder(" WHERE tank_id = ?");
        List<Object> params = new ArrayList<>(List.of(tankId));
        if (from != null) {
            where.append(" AND created_at >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND created_at < ?");
            params.add(to);
        }
        if (type != null) {
            where.append(" AND movement_type = ?");
            params.add(type);
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM fuel_stock_transactions" + where,
                "SELECT count(*) FROM fuel_stock_transactions" + where, ROW, request, SORT_FIELDS, params.toArray());
    }

    @Override
    public Optional<StockMovement> findById(long tankId, long movementId) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_stock_transactions WHERE id = ? AND tank_id = ?",
                ROW, movementId, tankId);
    }
}
