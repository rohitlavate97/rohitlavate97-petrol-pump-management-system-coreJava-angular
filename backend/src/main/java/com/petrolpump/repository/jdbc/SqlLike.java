package com.petrolpump.repository.jdbc;

/**
 * Safe substring patterns for {@code LIKE}. Bound parameters stop SQL injection, but inside a LIKE
 * pattern {@code %} and {@code _} are still wildcards: a search for {@code asha_} would also match
 * {@code ashaXk}. Use with {@code LIKE ? ESCAPE '\'}.
 */
public final class SqlLike {

    /** The SQL fragment to append after {@code LIKE ?}. */
    public static final String ESCAPE_CLAUSE = " ESCAPE '\\'";

    private SqlLike() {
        throw new AssertionError("Utility class");
    }

    /** Escapes backslash, {@code %} and {@code _} so the value matches literally. */
    public static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** {@code %value%} with the value escaped: "contains", literally. */
    public static String contains(String value) {
        return "%" + escape(value) + "%";
    }
}
