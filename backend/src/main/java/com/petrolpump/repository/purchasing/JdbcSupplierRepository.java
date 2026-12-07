package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.Supplier;
import com.petrolpump.entity.SupplierRestorer;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;
import com.petrolpump.repository.jdbc.SqlLike;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;

/** JDBC implementation of {@link SupplierRepository}. */
public final class JdbcSupplierRepository implements SupplierRepository {

    private static final String COLUMNS = "id, code, name, gstin, contact_person, phone, email, address, status, created_at, updated_at";
    private static final String LIVE = " WHERE deleted_at IS NULL";

    static final RowMapper<Supplier> ROW = (rs, row) -> SupplierRestorer.restore(
            rs.getLong("id"), rs.getString("code"), rs.getString("name"), rs.getString("gstin"),
            rs.getString("contact_person"), rs.getString("phone"), rs.getString("email"), rs.getString("address"),
            Columns.enumValue(rs, "status", SupplierStatus.class), Columns.instant(rs, "created_at"),
            Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcSupplierRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Supplier save(Supplier supplier) {
        Objects.requireNonNull(supplier, "supplier");
        if (supplier.isNew()) {
            supplier.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO suppliers (code, name, gstin, contact_person, phone, email, address, status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    supplier.code(), supplier.name(), supplier.gstin(), supplier.contactPerson(), supplier.phone(),
                    supplier.email(), supplier.address(), supplier.status(), supplier.createdAt(), supplier.updatedAt());
            supplier.assignId(id);
            return supplier;
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE suppliers
                   SET code = ?, name = ?, gstin = ?, contact_person = ?, phone = ?, email = ?, address = ?, status = ?, updated_at = ?
                 WHERE id = ? AND deleted_at IS NULL""",
                supplier.code(), supplier.name(), supplier.gstin(), supplier.contactPerson(), supplier.phone(),
                supplier.email(), supplier.address(), supplier.status(), now, supplier.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("Supplier", supplier.id());
        }
        supplier.markUpdated(now);
        return supplier;
    }

    @Override
    public Optional<Supplier> findById(Long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM suppliers" + LIVE + " AND id = ?", ROW, id);
    }

    @Override
    public Optional<Supplier> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM suppliers" + LIVE + " AND id = ? FOR UPDATE", ROW, id);
    }

    @Override
    public Map<Long, Supplier> findByIdsIncludingDeleted(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        List<Long> uniqueIds = ids.stream().distinct().toList();
        StringJoiner placeholders = new StringJoiner(", ");
        uniqueIds.forEach(ignored -> placeholders.add("?"));
        List<Supplier> found = jdbc.query("SELECT " + COLUMNS + " FROM suppliers WHERE id IN (" + placeholders + ")",
                ROW, uniqueIds.toArray());
        Map<Long, Supplier> byId = new LinkedHashMap<>(found.size());
        found.forEach(s -> byId.put(s.id(), s));
        return byId;
    }

    @Override
    public Page<Supplier> search(SupplierStatus status, String term, PageRequest request) {
        StringBuilder conditions = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (status != null) {
            conditions.append(" AND status = ?");
            params.add(status);
        }
        if (term != null && !term.isBlank()) {
            String stripped = term.strip();
            String upper = SqlLike.contains(stripped.toUpperCase(Locale.ROOT));
            String lower = SqlLike.contains(stripped.toLowerCase(Locale.ROOT));
            conditions.append(" AND (code LIKE ?" + SqlLike.ESCAPE_CLAUSE
                    + " OR lower(name) LIKE ?" + SqlLike.ESCAPE_CLAUSE
                    + " OR gstin LIKE ?" + SqlLike.ESCAPE_CLAUSE + ")");
            params.add(upper);
            params.add(lower);
            params.add(upper);
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM suppliers" + LIVE + conditions,
                "SELECT count(*) FROM suppliers" + LIVE + conditions, ROW, request, SORT_FIELDS, params.toArray());
    }

    @Override
    public boolean existsByCode(String code, Long excludingId) {
        return jdbc.queryForLong("SELECT count(*) FROM suppliers" + LIVE + " AND code = ? AND id <> ?",
                Supplier.normalizeCode(code), excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public boolean existsByGstin(String gstin, Long excludingId) {
        String normalized = Supplier.normalizeGstin(gstin);
        return normalized != null && jdbc.queryForLong("SELECT count(*) FROM suppliers" + LIVE
                + " AND gstin = ? AND id <> ?", normalized, excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public boolean isInUse(long id) {
        return jdbc.queryForLong("""
                SELECT count(*) FROM purchase_orders
                 WHERE supplier_id = ? AND status IN ('DRAFT', 'SUBMITTED', 'PARTIALLY_RECEIVED')""", id) > 0;
    }

    @Override
    public List<Supplier> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM suppliers" + LIVE + " ORDER BY id", ROW);
    }

    @Override
    public Page<Supplier> findAll(PageRequest request) {
        return search(null, null, request);
    }

    @Override
    public boolean existsById(Long id) {
        return jdbc.queryForLong("SELECT count(*) FROM suppliers" + LIVE + " AND id = ?", id) > 0;
    }

    @Override
    public long count() {
        return jdbc.queryForLong("SELECT count(*) FROM suppliers" + LIVE);
    }

    /** Soft delete: historical orders keep their foreign key; code and GSTIN become reusable. */
    @Override
    public boolean deleteById(Long id) {
        Instant now = clock.instant();
        return jdbc.update("UPDATE suppliers SET deleted_at = ?, updated_at = ?" + LIVE + " AND id = ?", now, now, id) > 0;
    }
}
