package com.petrolpump.repository.fuel;

import com.petrolpump.entity.FuelPriceChange;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/** JDBC implementation of {@link FuelPriceHistoryRepository}. */
public final class JdbcFuelPriceHistoryRepository implements FuelPriceHistoryRepository {

    static final RowMapper<FuelPriceChange> ROW = (rs, row) -> new FuelPriceChange(
            rs.getLong("id"), rs.getLong("fuel_category_id"), Columns.decimal(rs, "old_price"), Columns.decimal(rs, "new_price"),
            Columns.instant(rs, "effective_from"), Columns.longOrNull(rs, "changed_by"), rs.getString("reason"));

    private final JdbcTemplate jdbc;

    public JdbcFuelPriceHistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public void append(long fuelCategoryId, BigDecimal oldPrice, BigDecimal newPrice, Instant effectiveFrom, Long changedBy,
                       String reason) {
        jdbc.update("""
                INSERT INTO fuel_price_history (fuel_category_id, old_price, new_price, effective_from, changed_by, reason)
                VALUES (?, ?, ?, ?, ?, ?)""", fuelCategoryId, oldPrice, newPrice, effectiveFrom, changedBy, reason);
    }

    @Override
    public Page<FuelPriceChange> findByCategory(long fuelCategoryId, PageRequest request) {
        return jdbc.queryPage("""
                SELECT id, fuel_category_id, old_price, new_price, effective_from, changed_by, reason
                  FROM fuel_price_history WHERE fuel_category_id = ?""",
                "SELECT count(*) FROM fuel_price_history WHERE fuel_category_id = ?",
                ROW, request, SORT_FIELDS, fuelCategoryId);
    }
}
