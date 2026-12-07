package com.petrolpump.repository.jdbc;

import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.util.Locale;
import java.util.Objects;

/**
 * Builds the paging tail of a SELECT: {@code ORDER BY ... LIMIT ? OFFSET ?}.
 *
 * <p>Column names come <em>only</em> from {@link SortFields} (validated identifiers), never from
 * the request; {@code LIMIT}/{@code OFFSET} values are bound parameters. Ordering is explicit
 * about nulls ({@code ASC NULLS LAST}, {@code DESC NULLS FIRST} - PostgreSQL's defaults, spelled
 * out so the in-memory fake and the database agree), and always ends with the tie-break column
 * so rows with equal sort values cannot move between pages.
 */
public final class PageSql {

    private PageSql() {
        throw new AssertionError("Utility class");
    }

    /**
     * @param selectSql a SELECT without ORDER BY / LIMIT / OFFSET
     * @throws IllegalArgumentException if the SELECT already orders or limits its rows
     */
    public static String paged(String selectSql, Sort sort, SortFields fields) {
        Objects.requireNonNull(selectSql, "selectSql");
        String normalized = selectSql.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (normalized.contains(" order by ") || normalized.contains(" limit ") || normalized.contains(" offset ")) {
            throw new IllegalArgumentException("The base SELECT must not contain ORDER BY, LIMIT or OFFSET");
        }
        return selectSql.strip() + orderBy(sort, fields) + " LIMIT ? OFFSET ?";
    }

    static String orderBy(Sort sort, SortFields fields) {
        StringBuilder sql = new StringBuilder(" ORDER BY ");
        boolean tieBreakIncluded = false;
        for (Sort.Order order : sort.orders()) {
            String column = fields.column(order.property());
            tieBreakIncluded |= column.equals(fields.tieBreakColumn());
            sql.append(column).append(order.direction() == Sort.Direction.ASC ? " ASC NULLS LAST" : " DESC NULLS FIRST").append(", ");
        }
        if (tieBreakIncluded) {
            sql.setLength(sql.length() - 2);
        } else {
            sql.append(fields.tieBreakColumn()).append(" ASC");
        }
        return sql.toString();
    }
}
