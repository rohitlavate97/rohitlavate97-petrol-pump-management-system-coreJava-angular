package com.petrolpump.repository.maintenance;

import com.petrolpump.entity.NozzleMaintenanceLog;
import com.petrolpump.entity.NozzleMaintenanceLogRestorer;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link NozzleMaintenanceRepository}. */
public final class JdbcNozzleMaintenanceRepository implements NozzleMaintenanceRepository {

    private static final String COLUMNS = "id, nozzle_id, maintenance_type, description, status, started_at, completed_at, "
            + "cancelled_at, cost, performed_by, notes, started_by, completed_by, cancelled_by, created_at, updated_at";

    private static final String SUMMARY_METRICS = """
            count(*) FILTER (WHERE status = 'COMPLETED') AS completed_count,
            count(*) FILTER (WHERE status = 'IN_PROGRESS') AS in_progress_count,
            count(*) FILTER (WHERE status = 'CANCELLED') AS cancelled_count,
            COALESCE(ROUND((EXTRACT(EPOCH FROM COALESCE(SUM(completed_at - started_at) FILTER (WHERE status = 'COMPLETED'), INTERVAL '0')) * 1000)::numeric)::bigint, 0) AS total_duration_ms,
            COALESCE(SUM(cost) FILTER (WHERE status = 'COMPLETED'), 0)::numeric(12,2) AS total_cost""";

    static final RowMapper<NozzleMaintenanceLog> ROW = (rs, row) -> NozzleMaintenanceLogRestorer.restore(
            rs.getLong("id"), rs.getLong("nozzle_id"), Columns.enumValue(rs, "maintenance_type", MaintenanceType.class),
            rs.getString("description"), Columns.enumValue(rs, "status", MaintenanceStatus.class),
            Columns.instant(rs, "started_at"), Columns.instant(rs, "completed_at"), Columns.instant(rs, "cancelled_at"),
            Columns.decimal(rs, "cost"), rs.getString("performed_by"), rs.getString("notes"),
            rs.getLong("started_by"), Columns.longOrNull(rs, "completed_by"), Columns.longOrNull(rs, "cancelled_by"),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcNozzleMaintenanceRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public NozzleMaintenanceLog save(NozzleMaintenanceLog log) {
        Objects.requireNonNull(log, "log");
        if (log.isNew()) {
            log.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO nozzle_maintenance_logs (nozzle_id, maintenance_type, description, status, started_at,
                                                         performed_by, started_by, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    log.nozzleId(), log.maintenanceType(), log.description(), log.status(), log.startedAt(),
                    log.performedBy(), log.startedBy(), log.createdAt(), log.updatedAt());
            log.assignId(id);
            return log;
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE nozzle_maintenance_logs
                   SET status = ?, completed_at = ?, cancelled_at = ?, cost = ?, performed_by = ?, notes = ?,
                       completed_by = ?, cancelled_by = ?, updated_at = ?
                 WHERE id = ?""",
                log.status(), log.completedAt(), log.cancelledAt(), log.cost(), log.performedBy(), log.notes(),
                log.completedBy(), log.cancelledBy(), now, log.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("NozzleMaintenanceLog", log.id());
        }
        log.markUpdated(now);
        return log;
    }

    @Override
    public Optional<NozzleMaintenanceLog> findById(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM nozzle_maintenance_logs WHERE id = ?", ROW, id);
    }

    @Override
    public Optional<NozzleMaintenanceLog> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM nozzle_maintenance_logs WHERE id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public Optional<NozzleMaintenanceLog> findOpenByNozzle(long nozzleId) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM nozzle_maintenance_logs WHERE nozzle_id = ? AND status = 'IN_PROGRESS'",
                ROW, nozzleId);
    }

    @Override
    public Page<NozzleMaintenanceLog> search(Long nozzleId, Long dispenserId, Instant from, Instant to, MaintenanceType type,
                                             MaintenanceStatus status, PageRequest request) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> params = new ArrayList<>();
        if (nozzleId != null) {
            where.append(" AND nozzle_id = ?");
            params.add(nozzleId);
        }
        appendDispenserFilter(where, params, dispenserId);
        appendWindow(where, params, from, to);
        if (type != null) {
            where.append(" AND maintenance_type = ?");
            params.add(type);
        }
        if (status != null) {
            where.append(" AND status = ?");
            params.add(status);
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM nozzle_maintenance_logs" + where,
                "SELECT count(*) FROM nozzle_maintenance_logs" + where, ROW, request, SORT_FIELDS, params.toArray());
    }

    @Override
    public NozzleMaintenanceSummary summarizeByNozzle(long nozzleId, Instant from, Instant to) {
        StringBuilder where = new StringBuilder(" WHERE nozzle_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(nozzleId);
        appendWindow(where, params, from, to);
        return jdbc.queryForObject("SELECT " + SUMMARY_METRICS + " FROM nozzle_maintenance_logs" + where,
                (rs, row) -> mapSummary(nozzleId, rs), params.toArray());
    }

    @Override
    public List<NozzleMaintenanceSummary> summarizeAcrossNozzles(Long dispenserId, Instant from, Instant to) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        List<Object> params = new ArrayList<>();
        appendDispenserFilter(where, params, dispenserId);
        appendWindow(where, params, from, to);
        return jdbc.query("SELECT nozzle_id, " + SUMMARY_METRICS + " FROM nozzle_maintenance_logs" + where
                + " GROUP BY nozzle_id ORDER BY total_cost DESC, total_duration_ms DESC, nozzle_id ASC",
                (rs, row) -> mapSummary(rs.getLong("nozzle_id"), rs), params.toArray());
    }

    private static NozzleMaintenanceSummary mapSummary(long nozzleId, java.sql.ResultSet rs) throws java.sql.SQLException {
        return new NozzleMaintenanceSummary(nozzleId, rs.getLong("completed_count"), rs.getLong("in_progress_count"),
                rs.getLong("cancelled_count"), Duration.ofMillis(rs.getLong("total_duration_ms")),
                Columns.decimal(rs, "total_cost"));
    }

    private static void appendDispenserFilter(StringBuilder where, List<Object> params, Long dispenserId) {
        if (dispenserId != null) {
            where.append(" AND EXISTS (SELECT 1 FROM fuel_nozzles n WHERE n.id = nozzle_maintenance_logs.nozzle_id AND n.dispenser_id = ?)");
            params.add(dispenserId);
        }
    }

    private static void appendWindow(StringBuilder where, List<Object> params, Instant from, Instant to) {
        if (from != null) {
            where.append(" AND started_at >= ?");
            params.add(from);
        }
        if (to != null) {
            where.append(" AND started_at < ?");
            params.add(to);
        }
    }
}
