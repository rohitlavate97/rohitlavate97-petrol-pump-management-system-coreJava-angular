package com.petrolpump.repository.dispenser;

import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.DispenserRestorer;
import com.petrolpump.enums.DispenserStatus;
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

/** JDBC implementation of {@link DispenserRepository}. */
public final class JdbcDispenserRepository implements DispenserRepository {

    public static final SortFields SORT_FIELDS = SortFields.builder()
            .allow("code", "code")
            .allow("name", "name")
            .allow("installedOn", "installed_on")
            .allow("createdAt", "created_at")
            .defaultSort(Sort.by(Sort.Order.asc("code")))
            .build();

    private static final String COLUMNS = "id, code, name, make, serial_number, installed_on, status, created_at, updated_at";
    private static final String LIVE = " WHERE deleted_at IS NULL";

    static final RowMapper<Dispenser> ROW = (rs, row) -> DispenserRestorer.restore(
            rs.getLong("id"), rs.getString("code"), rs.getString("name"), rs.getString("make"), rs.getString("serial_number"),
            Columns.localDate(rs, "installed_on"), Columns.enumValue(rs, "status", DispenserStatus.class),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcDispenserRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Dispenser save(Dispenser dispenser) {
        Objects.requireNonNull(dispenser, "dispenser");
        if (dispenser.isNew()) {
            dispenser.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO dispensers (code, name, make, serial_number, installed_on, status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                    dispenser.code(), dispenser.name(), dispenser.make(), dispenser.serialNumber(), dispenser.installedOn(),
                    dispenser.status(), dispenser.createdAt(), dispenser.updatedAt());
            dispenser.assignId(id);
            return dispenser;
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE dispensers
                   SET code = ?, name = ?, make = ?, serial_number = ?, installed_on = ?, status = ?, updated_at = ?
                 WHERE id = ? AND deleted_at IS NULL""",
                dispenser.code(), dispenser.name(), dispenser.make(), dispenser.serialNumber(), dispenser.installedOn(),
                dispenser.status(), now, dispenser.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("Dispenser", dispenser.id());
        }
        dispenser.markUpdated(now);
        return dispenser;
    }

    @Override
    public Optional<Dispenser> findById(Long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM dispensers" + LIVE + " AND id = ?", ROW, id);
    }

    @Override
    public Optional<Dispenser> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM dispensers" + LIVE + " AND id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public Page<Dispenser> search(DispenserStatus status, String term, PageRequest request) {
        StringBuilder conditions = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (status != null) {
            conditions.append(" AND status = ?");
            params.add(status);
        }
        if (term != null && !term.isBlank()) {
            conditions.append(" AND (code LIKE ?" + SqlLike.ESCAPE_CLAUSE + " OR lower(name) LIKE ?" + SqlLike.ESCAPE_CLAUSE + ")");
            params.add(SqlLike.contains(term.strip().toUpperCase(Locale.ROOT)));
            params.add(SqlLike.contains(term.strip().toLowerCase(Locale.ROOT)));
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM dispensers" + LIVE + conditions,
                "SELECT count(*) FROM dispensers" + LIVE + conditions, ROW, request, SORT_FIELDS, params.toArray());
    }

    @Override
    public boolean existsByCode(String code, Long excludingId) {
        return jdbc.queryForLong("SELECT count(*) FROM dispensers" + LIVE + " AND code = ? AND id <> ?",
                Dispenser.normalizeCode(code), excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public boolean existsBySerialNumber(String serialNumber, Long excludingId) {
        String normalized = Dispenser.normalizeSerialNumber(serialNumber);
        return normalized != null && jdbc.queryForLong("SELECT count(*) FROM dispensers" + LIVE
                + " AND serial_number = ? AND id <> ?", normalized, excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public boolean isInUse(long id) {
        // Served by the unique index fuel_nozzles_number_key (dispenser_id first).
        return jdbc.queryForLong("SELECT count(*) FROM fuel_nozzles WHERE dispenser_id = ? AND deleted_at IS NULL", id) > 0;
    }

    @Override
    public List<Dispenser> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM dispensers" + LIVE + " ORDER BY id", ROW);
    }

    @Override
    public Page<Dispenser> findAll(PageRequest request) {
        return search(null, null, request);
    }

    @Override
    public boolean existsById(Long id) {
        return jdbc.queryForLong("SELECT count(*) FROM dispensers" + LIVE + " AND id = ?", id) > 0;
    }

    @Override
    public long count() {
        return jdbc.queryForLong("SELECT count(*) FROM dispensers" + LIVE);
    }

    /** Soft delete; the code and serial number become free for a replacement machine. */
    @Override
    public boolean deleteById(Long id) {
        Instant now = clock.instant();
        return jdbc.update("UPDATE dispensers SET deleted_at = ?, updated_at = ?" + LIVE + " AND id = ?", now, now, id) > 0;
    }
}
