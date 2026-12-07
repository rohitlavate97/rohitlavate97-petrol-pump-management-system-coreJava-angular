package com.petrolpump.repository.jdbc;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SqlParametersTest {

    enum PaymentMethod { CASH, UPI }

    private PreparedStatement statement;

    @BeforeEach
    void setUp() {
        statement = mock(PreparedStatement.class);
    }

    @Test
    @DisplayName("binds each supported type with the matching setter, in order from index 1")
    void bindsTypes() throws SQLException {
        LocalDate date = LocalDate.of(2026, 11, 22);

        SqlParameters.bind(statement, "PETROL", 3, 7L, new BigDecimal("105.50"), true, date, PaymentMethod.UPI, null);

        verify(statement).setString(1, "PETROL");
        verify(statement).setInt(2, 3);
        verify(statement).setLong(3, 7L);
        verify(statement).setBigDecimal(4, new BigDecimal("105.50"));
        verify(statement).setBoolean(5, true);
        verify(statement).setObject(6, date);
        verify(statement).setString(7, "UPI");
        verify(statement).setNull(8, Types.NULL);
    }

    @Test
    @DisplayName("Instant is bound as a UTC OffsetDateTime (TIMESTAMPTZ)")
    void instant() throws SQLException {
        SqlParameters.bind(statement, Instant.parse("2026-11-22T04:30:00Z"));

        verify(statement).setObject(1, OffsetDateTime.of(2026, 11, 22, 4, 30, 0, 0, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("double and float are rejected: money must be BigDecimal")
    void floatingPointRejected() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> SqlParameters.bind(statement, 105.5));

        assertTrue(e.getMessage().contains("BigDecimal"));
        assertThrows(IllegalArgumentException.class, () -> SqlParameters.bind(statement, 1.5f));
    }

    @Test
    @DisplayName("unsupported types fail fast with the index")
    void unsupported() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> SqlParameters.bind(statement, "ok", new Object()));

        assertTrue(e.getMessage().contains("index 2"));
    }
}
