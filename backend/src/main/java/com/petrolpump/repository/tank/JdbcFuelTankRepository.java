package com.petrolpump.repository.tank;

import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.FuelTankRestorer;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;
import com.petrolpump.repository.jdbc.SqlLike;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link FuelTankRepository}. */
public final class JdbcFuelTankRepository implements FuelTankRepository {

    public static final SortFields SORT_FIELDS = SortFields.builder()
            .allow("tankNumber", "tank_number")
            .allow("capacityLitres", "capacity_litres")
            .allow("currentStockLitres", "current_stock_litres")
            .allow("createdAt", "created_at")
            .defaultSort(Sort.by(Sort.Order.asc("tankNumber")))
            .build();

    private static final String COLUMNS = """
            id, tank_number, fuel_category_id, capacity_litres, current_stock_litres, min_threshold_litres, status,
            created_at, updated_at""";
    private static final String LIVE = " WHERE deleted_at IS NULL";

    static final RowMapper<FuelTank> ROW = (rs, row) -> FuelTankRestorer.restore(
            rs.getLong("id"), rs.getString("tank_number"), rs.getLong("fuel_category_id"),
            Columns.decimal(rs, "capacity_litres"), Columns.decimal(rs, "current_stock_litres"),
            Columns.decimal(rs, "min_threshold_litres"), Columns.enumValue(rs, "status", TankStatus.class),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcFuelTankRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public FuelTank save(FuelTank tank) {
        Objects.requireNonNull(tank, "tank");
        if (tank.isNew()) {
            tank.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO fuel_tanks (tank_number, fuel_category_id, capacity_litres, current_stock_litres,
                                            min_threshold_litres, status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                    tank.tankNumber(), tank.fuelCategoryId(), tank.capacityLitres(), tank.currentStockLitres(),
                    tank.minThresholdLitres(), tank.status(), tank.createdAt(), tank.updatedAt());
            tank.assignId(id);
            return tank;
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE fuel_tanks
                   SET tank_number = ?, fuel_category_id = ?, capacity_litres = ?, current_stock_litres = ?,
                       min_threshold_litres = ?, status = ?, updated_at = ?
                 WHERE id = ? AND deleted_at IS NULL""",
                tank.tankNumber(), tank.fuelCategoryId(), tank.capacityLitres(), tank.currentStockLitres(),
                tank.minThresholdLitres(), tank.status(), now, tank.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("FuelTank", tank.id());
        }
        tank.markUpdated(now);
        return tank;
    }

    @Override
    public Optional<FuelTank> findById(Long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_tanks" + LIVE + " AND id = ?", ROW, id);
    }

    @Override
    public Optional<FuelTank> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_tanks" + LIVE + " AND id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public Page<FuelTank> search(TankStatus status, Long fuelCategoryId, String term, PageRequest request) {
        StringBuilder conditions = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (status != null) {
            conditions.append(" AND status = ?");
            params.add(status);
        }
        if (fuelCategoryId != null) {
            conditions.append(" AND fuel_category_id = ?");
            params.add(fuelCategoryId);
        }
        if (term != null && !term.isBlank()) {
            conditions.append(" AND tank_number LIKE ?" + SqlLike.ESCAPE_CLAUSE);
            params.add(SqlLike.contains(term.strip().toUpperCase(Locale.ROOT)));
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM fuel_tanks" + LIVE + conditions,
                "SELECT count(*) FROM fuel_tanks" + LIVE + conditions, ROW, request, SORT_FIELDS, params.toArray());
    }

    @Override
    public boolean existsByNumber(String tankNumber, Long excludingId) {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_tanks" + LIVE + " AND tank_number = ? AND id <> ?",
                FuelTank.normalizeNumber(tankNumber), excludingId == null ? -1L : excludingId) > 0;
    }

    /** The ranking needs every candidate, so no paging here; a station has a handful of tanks. */
    @Override
    public List<FuelTank> findActiveBelowThreshold() {
        return jdbc.query("SELECT " + COLUMNS + " FROM fuel_tanks" + LIVE
                + " AND status = ? AND current_stock_litres < min_threshold_litres", ROW, TankStatus.ACTIVE);
    }

    @Override
    public boolean isInUse(long id) {
        // Served by the partial index fuel_nozzles_tank_idx.
        return jdbc.queryForLong("SELECT count(*) FROM fuel_nozzles WHERE tank_id = ? AND deleted_at IS NULL", id) > 0;
    }

    @Override
    public List<FuelTank> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM fuel_tanks" + LIVE + " ORDER BY id", ROW);
    }

    @Override
    public Page<FuelTank> findAll(PageRequest request) {
        return search(null, null, null, request);
    }

    @Override
    public boolean existsById(Long id) {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_tanks" + LIVE + " AND id = ?", id) > 0;
    }

    @Override
    public long count() {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_tanks" + LIVE);
    }

    /** Soft delete; the ledger keeps its foreign key and the tank number becomes free. */
    @Override
    public boolean deleteById(Long id) {
        Instant now = clock.instant();
        return jdbc.update("UPDATE fuel_tanks SET deleted_at = ?, updated_at = ?" + LIVE + " AND id = ?", now, now, id) > 0;
    }
}
