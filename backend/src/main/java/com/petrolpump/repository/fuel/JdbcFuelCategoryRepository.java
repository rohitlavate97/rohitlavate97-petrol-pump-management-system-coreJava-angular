package com.petrolpump.repository.fuel;

import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelCategoryRestorer;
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

/** JDBC implementation of {@link FuelCategoryRepository}. */
public final class JdbcFuelCategoryRepository implements FuelCategoryRepository {

    public static final SortFields SORT_FIELDS = SortFields.builder()
            .allow("code", "code")
            .allow("name", "name")
            .allow("pricePerLitre", "price_per_litre")
            .allow("createdAt", "created_at")
            .defaultSort(Sort.by(Sort.Order.asc("name")))
            .build();

    private static final String COLUMNS = "id, code, name, description, price_per_litre, active, created_at, updated_at";
    private static final String NOT_DELETED = " WHERE deleted_at IS NULL";

    static final RowMapper<FuelCategory> ROW = (rs, row) -> FuelCategoryRestorer.restore(
            rs.getLong("id"), rs.getString("code"), rs.getString("name"), rs.getString("description"),
            Columns.decimal(rs, "price_per_litre"), rs.getBoolean("active"),
            Columns.instant(rs, "created_at"), Columns.instant(rs, "updated_at"));

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcFuelCategoryRepository(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public FuelCategory save(FuelCategory category) {
        Objects.requireNonNull(category, "category");
        if (category.isNew()) {
            category.markCreated(clock.instant());
            long id = jdbc.insertAndReturnId("""
                    INSERT INTO fuel_categories (code, name, description, price_per_litre, active, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    category.code(), category.name(), category.description(), category.pricePerLitre(),
                    category.isActive(), category.createdAt(), category.updatedAt());
            category.assignId(id);
            return category;
        }
        Instant now = clock.instant();
        int updated = jdbc.update("""
                UPDATE fuel_categories
                   SET code = ?, name = ?, description = ?, price_per_litre = ?, active = ?, updated_at = ?
                 WHERE id = ? AND deleted_at IS NULL""",
                category.code(), category.name(), category.description(), category.pricePerLitre(), category.isActive(),
                now, category.id());
        if (updated == 0) {
            throw new ResourceNotFoundException("FuelCategory", category.id());
        }
        category.markUpdated(now);
        return category;
    }

    @Override
    public Optional<FuelCategory> findById(Long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_categories" + NOT_DELETED + " AND id = ?", ROW, id);
    }

    @Override
    public Optional<FuelCategory> findByIdForUpdate(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM fuel_categories" + NOT_DELETED + " AND id = ? FOR UPDATE",
                ROW, id);
    }

    @Override
    public Page<FuelCategory> search(Boolean active, String term, PageRequest request) {
        StringBuilder conditions = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (active != null) {
            conditions.append(" AND active = ?");
            params.add(active);
        }
        if (term != null && !term.isBlank()) {
            String pattern = SqlLike.contains(term.strip().toLowerCase(Locale.ROOT));
            conditions.append(" AND (lower(code) LIKE ?" + SqlLike.ESCAPE_CLAUSE + " OR lower(name) LIKE ?" + SqlLike.ESCAPE_CLAUSE + ")");
            params.add(pattern);
            params.add(pattern);
        }
        return jdbc.queryPage("SELECT " + COLUMNS + " FROM fuel_categories" + NOT_DELETED + conditions,
                "SELECT count(*) FROM fuel_categories" + NOT_DELETED + conditions, ROW, request, SORT_FIELDS, params.toArray());
    }

    @Override
    public boolean existsByCode(String code, Long excludingId) {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_categories" + NOT_DELETED + " AND code = ? AND id <> ?",
                FuelCategory.normalizeCode(code), excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public boolean existsByName(String name, Long excludingId) {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_categories" + NOT_DELETED + " AND lower(name) = lower(?) AND id <> ?",
                name.strip(), excludingId == null ? -1L : excludingId) > 0;
    }

    @Override
    public boolean isInUse(long id) {
        // Live tanks (10A) or any historical sale item (13A).
        return jdbc.queryForLong("SELECT count(*) FROM fuel_tanks WHERE fuel_category_id = ? AND deleted_at IS NULL", id) > 0
                || jdbc.queryForLong("SELECT count(*) FROM sale_items WHERE fuel_category_id = ?", id) > 0;
    }

    @Override
    public List<FuelCategory> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM fuel_categories" + NOT_DELETED + " ORDER BY id", ROW);
    }

    @Override
    public Page<FuelCategory> findAll(PageRequest request) {
        return search(null, null, request);
    }

    @Override
    public boolean existsById(Long id) {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_categories" + NOT_DELETED + " AND id = ?", id) > 0;
    }

    @Override
    public long count() {
        return jdbc.queryForLong("SELECT count(*) FROM fuel_categories" + NOT_DELETED);
    }

    /** Soft delete: history keeps its foreign key; code and name become free again. */
    @Override
    public boolean deleteById(Long id) {
        Instant now = clock.instant();
        return jdbc.update("UPDATE fuel_categories SET deleted_at = ?, updated_at = ?" + NOT_DELETED + " AND id = ?",
                now, now, id) > 0;
    }
}
