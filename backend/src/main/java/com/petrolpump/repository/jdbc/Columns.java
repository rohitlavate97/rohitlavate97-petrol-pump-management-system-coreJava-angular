package com.petrolpump.repository.jdbc;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/**
 * Null-safe column readers for row mappers.
 *
 * <p>The trap they avoid: {@code ResultSet.getLong} and {@code getInt} return primitives, so a
 * SQL {@code NULL} comes back as {@code 0} - indistinguishable from a real zero. The JDBC way is
 * to read, then ask {@code wasNull()}. {@code getBigDecimal} and {@code getString} already
 * return {@code null}. Java time types are read with {@code getObject(column, Type.class)}
 * (JDBC 4.2) instead of the legacy {@code java.sql.Date/Timestamp}, which carry time-zone bugs.
 */
public final class Columns {

    private Columns() {
        throw new AssertionError("Utility class");
    }

    /** For nullable {@code BIGINT} columns such as optional foreign keys. */
    public static Long longOrNull(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    public static Integer intOrNull(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    /** {@code NUMERIC} columns: exact value and scale, {@code null} for SQL NULL. */
    public static BigDecimal decimal(ResultSet rs, String column) throws SQLException {
        return rs.getBigDecimal(column);
    }

    /** {@code DATE} columns. */
    public static LocalDate localDate(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalDate.class);
    }

    /** {@code TIME} columns. */
    public static LocalTime localTime(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, LocalTime.class);
    }

    /** {@code TIMESTAMPTZ} columns as an instant (PostgreSQL returns them in UTC). */
    public static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    /**
     * Enum stored as its name in a {@code VARCHAR} column (paired with a CHECK constraint).
     *
     * @throws IllegalStateException if the database holds a value the enum doesn't know -
     *         schema and code are out of sync, which must not be silently mapped to {@code null}
     */
    public static <E extends Enum<E>> E enumValue(ResultSet rs, String column, Class<E> type) throws SQLException {
        String value = rs.getString(column);
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Column " + column + " holds unknown " + type.getSimpleName() + " '" + value + "'", e);
        }
    }
}
