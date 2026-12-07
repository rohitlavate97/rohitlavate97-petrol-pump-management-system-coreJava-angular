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
import java.util.Objects;

/** JDBC implementation of {@link StockLedgerRepository}. */
public final class JdbcStockLedgerRepository implements StockLedgerRepository {

    static final RowMapper<StockMovement> ROW = (rs, row) -> new StockMovement(
            rs.getLong("id"), rs.getLong("tank_id"), Columns.enumValue(rs, "movement_type", StockMovementType.class),
            Columns.decimal(rs, "quantity_litres"), Columns.decimal(rs, "balance_after_litres"), rs.getString("reason"),
            Columns.longOrNull(rs, "created_by"), Columns.instant(rs, "created_at"));

    private final JdbcTemplate jdbc;

    public JdbcStockLedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public long append(long tankId, StockMovementType type, BigDecimal signedQuantity, BigDecimal balanceAfter, String reason,
                       Long createdBy, Instant at) {
        return jdbc.insertAndReturnId("""
                INSERT INTO fuel_stock_transactions (tank_id, movement_type, quantity_litres, balance_after_litres, reason,
                                                     created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", tankId, type, signedQuantity, balanceAfter, reason, createdBy, at);
    }

    @Override
    public Page<StockMovement> findByTank(long tankId, PageRequest request) {
        return jdbc.queryPage("""
                SELECT id, tank_id, movement_type, quantity_litres, balance_after_litres, reason, created_by, created_at
                  FROM fuel_stock_transactions WHERE tank_id = ?""",
                "SELECT count(*) FROM fuel_stock_transactions WHERE tank_id = ?", ROW, request, SORT_FIELDS, tankId);
    }
}
