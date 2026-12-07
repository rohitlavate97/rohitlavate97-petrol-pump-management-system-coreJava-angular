package com.petrolpump.repository.nozzle;

import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelNozzleRestorer;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link FuelNozzleRepository}. */
public final class JdbcFuelNozzleRepository implements FuelNozzleRepository {

    private static final String COLUMNS = "id, dispenser_id, nozzle_number, tank_id, opening_meter_reading, "
            + "current_meter_reading, status, created_at, updated_at";
    private static final String LIVE = " WHERE deleted_at IS NULL";

    static final RowMapper<FuelNozzle> ROW = (rs, row) -> FuelNozzleRestorer.restore(
            rs.getLong("id"), rs.getLong("dispenser_id"), rs.getInt("nozzle_number"), rs.getLong("tank_id"),
            rs.getBigDecimal("opening_meter_reading"), rs.getBigDecimal("current_meter_reading"),
            Columns.enumValue(rs, "status", NozzleStatus.class), Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcFuelNozzleRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** The meter readings are not updated here: the opening one is fixed and {@link #updateMeterReading} owns the current one. */
    @Override
    public FuelNozzle save(FuelNozzle nozzle) {
        Objects.requireNonNull(nozzle, "nozzle");
        if (nozzle.isNew()) {
            nozzle.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO fuel_nozzles (dispenser_id, nozzle_number, tank_id, opening_meter_reading, current_meter_reading,
                                              status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                    nozzle.dispenserId(), nozzle.nozzleNumber(), nozzle.tankId(), nozzle.openingMeterReading(),
                    nozzle.currentMeterReading(), nozzle.status(), nozzle.createdAt(), nozzle.updatedAt());
            nozzle.assignId(id);
            return nozzle;
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE fuel_nozzles SET nozzle_number = ?, tank_id = ?, status = ?, updated_at = ?
                 WHERE id = ? AND deleted_at IS NULL""",
                nozzle.nozzleNumber(), nozzle.tankId(), nozzle.status(), now, nozzle.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("FuelNozzle", nozzle.id());
        }
        nozzle.markUpdated(now);
        return nozzle;
    }

    @Override
    public Optional<FuelNozzle> findById(Long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_nozzles" + LIVE + " AND id = ?", ROW, id);
    }

    @Override
    public Optional<FuelNozzle> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_nozzles" + LIVE + " AND id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public List<FuelNozzle> findByDispenser(long dispenserId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM fuel_nozzles" + LIVE + " AND dispenser_id = ? ORDER BY nozzle_number",
                ROW, dispenserId);
    }

    @Override
    public Page<FuelNozzle> search(Long dispenserId, Long tankId, NozzleStatus status, PageRequest request) {
        StringBuilder conditions = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (dispenserId != null) {
            conditions.append(" AND dispenser_id = ?");
            params.add(dispenserId);
        }
        if (tankId != null) {
            conditions.append(" AND tank_id = ?");
            params.add(tankId);
        }
        if (status != null) {
            conditions.append(" AND status = ?");
            params.add(status);
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM fuel_nozzles" + LIVE + conditions,
                "SELECT count(*) FROM fuel_nozzles" + LIVE + conditions, ROW, request, SORT_FIELDS, params.toArray());
    }

    @Override
    public boolean existsByNumber(long dispenserId, int nozzleNumber, Long excludingId) {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_nozzles" + LIVE + " AND dispenser_id = ? AND nozzle_number = ? AND id <> ?",
                dispenserId, nozzleNumber, excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public void updateMeterReading(long id, BigDecimal reading) {
        int updated = jdbc.update("UPDATE fuel_nozzles SET current_meter_reading = ?, updated_at = ?" + LIVE + " AND id = ?",
                reading, clock.instant(), id);
        if (updated == 0) {
            throw new ResourceNotFoundException("FuelNozzle", id);
        }
    }

    /** Served by the partial unique index nozzle_meter_readings_one_open. */
    @Override
    public boolean hasOpenReading(long id) {
        return jdbc.queryForLong("SELECT count(*) FROM nozzle_meter_readings WHERE nozzle_id = ? AND closing_reading IS NULL", id) > 0;
    }

    /** Served by the partial unique index nozzle_maintenance_logs_one_open. */
    @Override
    public boolean hasOpenMaintenance(long id) {
        return jdbc.queryForLong("SELECT count(*) FROM nozzle_maintenance_logs WHERE nozzle_id = ? AND status = 'IN_PROGRESS'", id) > 0;
    }

    @Override
    public List<FuelNozzle> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM fuel_nozzles" + LIVE + " ORDER BY id", ROW);
    }

    @Override
    public Page<FuelNozzle> findAll(PageRequest request) {
        return search(null, null, null, request);
    }

    @Override
    public boolean existsById(Long id) {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_nozzles" + LIVE + " AND id = ?", id) > 0;
    }

    @Override
    public long count() {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_nozzles" + LIVE);
    }

    /** Soft delete; the number becomes free on the dispenser, readings and sales keep the row. */
    @Override
    public boolean deleteById(Long id) {
        Instant now = clock.instant();
        return jdbc.update("UPDATE fuel_nozzles SET deleted_at = ?, updated_at = ?" + LIVE + " AND id = ?", now, now, id) > 0;
    }
}
