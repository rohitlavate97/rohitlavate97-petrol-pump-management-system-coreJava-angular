package com.petrolpump.repository.jdbc;

import com.petrolpump.exception.DataAccessException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DataIntegrityViolationException.Kind;
import com.petrolpump.exception.TransientDataAccessException;

import java.sql.SQLException;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns {@link SQLException} into the application's unchecked {@link DataAccessException}
 * hierarchy, using the standard five-character <b>SQLSTATE</b> rather than vendor error codes or
 * message text (the first two characters are the class: {@code 23} integrity, {@code 40}
 * transaction rollback, {@code 08} connection).
 *
 * <p>The constraint name is taken from PostgreSQL's message ({@code ... constraint "name"})
 * so this class has no compile-time dependency on the driver.
 */
public final class SqlExceptionTranslator {

    private static final Map<String, Kind> INTEGRITY = Map.of(
            "23505", Kind.UNIQUE,
            "23503", Kind.FOREIGN_KEY,
            "23514", Kind.CHECK,
            "23502", Kind.NOT_NULL,
            "23P01", Kind.EXCLUSION);

    /** serialization_failure, deadlock_detected, lock_not_available, admin/crash shutdown. */
    private static final Set<String> TRANSIENT = Set.of("40001", "40P01", "55P03", "57P01", "57P02", "57P03");

    private static final Pattern CONSTRAINT = Pattern.compile("constraint \"([^\"]+)\"");

    private SqlExceptionTranslator() {
        throw new AssertionError("Utility class");
    }

    /**
     * @param operation short description for the message, e.g. {@code "insert into fuel_categories"}
     */
    public static DataAccessException translate(String operation, SQLException e) {
        String state = e.getSQLState();
        String message = operation + " failed: " + e.getMessage();
        if (state != null) {
            Kind kind = INTEGRITY.get(state);
            if (kind != null) {
                return new DataIntegrityViolationException(kind, constraintName(e.getMessage()), message, e);
            }
            if (TRANSIENT.contains(state) || state.startsWith("08")) {
                return new TransientDataAccessException(message, e);
            }
        }
        return new DataAccessException(message, e);
    }

    static String constraintName(String message) {
        if (message == null) {
            return null;
        }
        Matcher matcher = CONSTRAINT.matcher(message);
        return matcher.find() ? matcher.group(1) : null;
    }
}
