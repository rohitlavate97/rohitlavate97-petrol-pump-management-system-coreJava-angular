package com.petrolpump.repository.jdbc;

import com.petrolpump.exception.DataAccessException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.TransientDataAccessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class SqlExceptionTranslatorTest {

    private static DataAccessException translate(String message, String sqlState) {
        return SqlExceptionTranslator.translate("insert into fuel_categories", new SQLException(message, sqlState));
    }

    @Test
    @DisplayName("integrity violations keep their kind and the constraint name")
    void integrity() {
        DataIntegrityViolationException unique = assertInstanceOf(DataIntegrityViolationException.class, translate(
                "ERROR: duplicate key value violates unique constraint \"fuel_categories_code_key\"", "23505"));
        DataIntegrityViolationException check = assertInstanceOf(DataIntegrityViolationException.class, translate(
                "ERROR: new row for relation \"fuel_tanks\" violates check constraint \"fuel_tanks_stock_check\"", "23514"));

        assertEquals(DataIntegrityViolationException.Kind.UNIQUE, unique.kind());
        assertEquals("fuel_categories_code_key", unique.constraint());
        assertEquals(DataIntegrityViolationException.Kind.CHECK, check.kind());
        assertEquals("fuel_tanks_stock_check", check.constraint());
        assertEquals(DataIntegrityViolationException.Kind.FOREIGN_KEY,
                ((DataIntegrityViolationException) translate("fk", "23503")).kind());
        assertEquals(DataIntegrityViolationException.Kind.NOT_NULL,
                ((DataIntegrityViolationException) translate("nn", "23502")).kind());
        assertEquals(DataIntegrityViolationException.Kind.EXCLUSION,
                ((DataIntegrityViolationException) translate("ex", "23P01")).kind());
    }

    @Test
    @DisplayName("serialization failures, deadlocks, lock timeouts and connection errors are transient")
    void transientErrors() {
        for (String state : new String[] {"40001", "40P01", "55P03", "08006", "08001", "57P01"}) {
            assertInstanceOf(TransientDataAccessException.class, translate("x", state), state);
        }
    }

    @Test
    @DisplayName("everything else is a generic DataAccessException keeping the cause")
    void generic() {
        SQLException syntax = new SQLException("ERROR: syntax error at or near \"FORM\"", "42601");

        DataAccessException e = SqlExceptionTranslator.translate("select", syntax);

        assertEquals(DataAccessException.class, e.getClass());
        assertSame(syntax, e.getCause());
        assertEquals(DataAccessException.class, translate("no state", null).getClass());
    }

    @Test
    @DisplayName("constraint name is null when the message has none")
    void noConstraintName() {
        assertNull(SqlExceptionTranslator.constraintName("ERROR: null value in column \"name\""));
        assertNull(SqlExceptionTranslator.constraintName(null));
    }
}
