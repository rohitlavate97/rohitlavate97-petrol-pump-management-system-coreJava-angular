package com.petrolpump.paging;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The sortable fields of one resource: an allow-list mapping API property names to database
 * columns, plus the default order.
 *
 * <p><b>Why a whitelist matters:</b> SQL cannot bind a column name as a {@code ?} parameter, so
 * {@code ORDER BY} is the one place where text from the request ends up in the SQL string. Only
 * properties listed here are accepted, and only their pre-validated column names are ever used -
 * {@code ?sort=name;DROP TABLE sales} can never reach the database. It also keeps the API stable
 * when columns are renamed.
 *
 * <pre>{@code
 * static final SortFields SORT = SortFields.builder()
 *         .allow("name", "name")
 *         .allow("pricePerLitre", "price_per_litre")
 *         .defaultSort(Sort.by(Sort.Order.asc("name")))
 *         .build();
 * }</pre>
 */
public final class SortFields {

    /** At most this many sort orders per request. */
    public static final int MAX_ORDERS = 3;

    /** Plain lower-case SQL identifiers, optionally table-qualified ({@code s.sale_time}). */
    private static final Pattern COLUMN = Pattern.compile("([a-z_][a-z0-9_]*\\.)?[a-z_][a-z0-9_]*");

    private final Map<String, String> columnsByProperty;
    private final Sort defaultSort;
    private final String tieBreakColumn;

    private SortFields(Map<String, String> columnsByProperty, Sort defaultSort, String tieBreakColumn) {
        this.columnsByProperty = Collections.unmodifiableMap(new LinkedHashMap<>(columnsByProperty));
        this.defaultSort = defaultSort;
        this.tieBreakColumn = tieBreakColumn;
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean allows(String property) {
        return columnsByProperty.containsKey(property);
    }

    /** @throws IllegalArgumentException for a property that is not sortable */
    public String column(String property) {
        String column = columnsByProperty.get(property);
        if (column == null) {
            throw new IllegalArgumentException(notAllowedMessage(property));
        }
        return column;
    }

    /** Sortable property names in alphabetical order (for error messages and docs). */
    public Set<String> properties() {
        return Collections.unmodifiableSet(new TreeSet<>(columnsByProperty.keySet()));
    }

    public Sort defaultSort() {
        return defaultSort;
    }

    /** Unique column appended to every ORDER BY so equal sort values keep a stable order (default {@code id}). */
    public String tieBreakColumn() {
        return tieBreakColumn;
    }

    /**
     * The requested orders if all are allowed, the default sort if none were requested.
     *
     * @throws IllegalArgumentException for an unknown property or too many orders
     */
    public Sort resolve(List<Sort.Order> requested) {
        if (requested.isEmpty()) {
            return defaultSort;
        }
        if (requested.size() > MAX_ORDERS) {
            throw new IllegalArgumentException("At most " + MAX_ORDERS + " sort orders are allowed");
        }
        for (Sort.Order order : requested) {
            if (!allows(order.property())) {
                throw new IllegalArgumentException(notAllowedMessage(order.property()));
            }
        }
        return new Sort(requested);
    }

    private String notAllowedMessage(String property) {
        return "Cannot sort by '" + property + "'; sortable fields: " + properties();
    }

    /** Collects allowed fields; use on the startup thread only. */
    public static final class Builder {

        private final Map<String, String> columns = new LinkedHashMap<>();
        private Sort defaultSort = Sort.unsorted();
        private String tieBreakColumn = "id";

        private Builder() {
        }

        /**
         * @throws IllegalArgumentException if the column is not a plain SQL identifier or the
         *                                  property is already allowed
         */
        public Builder allow(String property, String column) {
            Objects.requireNonNull(property, "property");
            Objects.requireNonNull(column, "column");
            if (!COLUMN.matcher(column).matches()) {
                throw new IllegalArgumentException("Not a safe SQL column name: '" + column + "'");
            }
            if (columns.putIfAbsent(property, column) != null) {
                throw new IllegalArgumentException("Sort property '" + property + "' is already allowed");
            }
            return this;
        }

        /** Overrides the {@code id} tie-break, e.g. {@code s.id} when the query joins tables. */
        public Builder tieBreakColumn(String column) {
            Objects.requireNonNull(column, "column");
            if (!COLUMN.matcher(column).matches()) {
                throw new IllegalArgumentException("Not a safe SQL column name: '" + column + "'");
            }
            this.tieBreakColumn = column;
            return this;
        }

        public Builder defaultSort(Sort sort) {
            this.defaultSort = Objects.requireNonNull(sort, "sort");
            return this;
        }

        /** @throws IllegalArgumentException if the default sort uses a property not allowed */
        public SortFields build() {
            for (Sort.Order order : defaultSort.orders()) {
                if (!columns.containsKey(order.property())) {
                    throw new IllegalArgumentException("Default sort property '" + order.property() + "' is not allowed");
                }
            }
            return new SortFields(columns, defaultSort, tieBreakColumn);
        }
    }
}
