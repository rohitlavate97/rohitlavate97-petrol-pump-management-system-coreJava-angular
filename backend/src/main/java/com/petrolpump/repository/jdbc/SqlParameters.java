package com.petrolpump.repository.jdbc;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Binds Java values to {@code ?} placeholders - the only way values enter SQL in this
 * application. Binding sends the value separately from the SQL text, so input such as
 * {@code ' OR '1'='1} is just a string to the database: SQL injection is impossible by
 * construction (identifiers are handled by {@link com.petrolpump.paging.SortFields}).
 *
 * <p>Supported types are listed explicitly; anything else fails fast. {@code double} and
 * {@code float} are rejected on purpose: money and litres must be {@code BigDecimal}.
 */
public final class SqlParameters {

    private SqlParameters() {
        throw new AssertionError("Utility class");
    }

    /** Binds {@code params} to placeholders 1..n in order. */
    public static void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            bind(statement, i + 1, params[i]);
        }
    }

    static void bind(PreparedStatement statement, int index, Object value) throws SQLException {
        // Pattern matching for switch, including `case null` (Java 21): every supported type in
        // one exhaustive-looking table, with an explicit failure for the rest.
        switch (value) {
            case null -> statement.setNull(index, Types.NULL);
            case String text -> statement.setString(index, text);
            case Integer number -> statement.setInt(index, number);
            case Long number -> statement.setLong(index, number);
            case BigDecimal decimal -> statement.setBigDecimal(index, decimal);
            case Boolean flag -> statement.setBoolean(index, flag);
            case LocalDate date -> statement.setObject(index, date);
            case LocalTime time -> statement.setObject(index, time);
            case OffsetDateTime dateTime -> statement.setObject(index, dateTime);
            // The PostgreSQL driver has no Instant mapping; a UTC OffsetDateTime is a TIMESTAMPTZ.
            case Instant instant -> statement.setObject(index, instant.atOffset(ZoneOffset.UTC));
            case Enum<?> constant -> statement.setString(index, constant.name());
            case UUID uuid -> statement.setObject(index, uuid);
            case byte[] bytes -> statement.setBytes(index, bytes);
            case Double ignored -> throw new IllegalArgumentException(
                    "Parameter " + index + " is a double; use BigDecimal for money and quantities");
            case Float ignored -> throw new IllegalArgumentException(
                    "Parameter " + index + " is a float; use BigDecimal for money and quantities");
            default -> throw new IllegalArgumentException(
                    "Unsupported SQL parameter type " + value.getClass().getName() + " at index " + index);
        }
    }
}
