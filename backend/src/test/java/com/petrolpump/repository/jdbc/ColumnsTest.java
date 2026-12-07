package com.petrolpump.repository.jdbc;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ColumnsTest {

    enum SaleStatus { COMPLETED, CANCELLED }

    private ResultSet rs;

    @BeforeEach
    void setUp() {
        rs = mock(ResultSet.class);
    }

    @Test
    @DisplayName("SQL NULL in a BIGINT column is null, not 0")
    void nullLong() throws SQLException {
        when(rs.getLong("customer_id")).thenReturn(0L);
        when(rs.wasNull()).thenReturn(true);

        assertNull(Columns.longOrNull(rs, "customer_id"));
    }

    @Test
    @DisplayName("a real zero stays zero")
    void realZero() throws SQLException {
        when(rs.getInt("late_minutes")).thenReturn(0);
        when(rs.wasNull()).thenReturn(false);

        assertEquals(0, Columns.intOrNull(rs, "late_minutes"));
    }

    @Test
    @DisplayName("java.time values are read with getObject(column, Type.class)")
    void javaTime() throws SQLException {
        when(rs.getObject("business_date", LocalDate.class)).thenReturn(LocalDate.of(2026, 11, 22));
        when(rs.getObject("created_at", OffsetDateTime.class))
                .thenReturn(OffsetDateTime.of(2026, 11, 22, 4, 30, 0, 0, ZoneOffset.UTC));

        assertEquals(LocalDate.of(2026, 11, 22), Columns.localDate(rs, "business_date"));
        assertEquals(Instant.parse("2026-11-22T04:30:00Z"), Columns.instant(rs, "created_at"));
        assertNull(Columns.instant(rs, "deleted_at"));
    }

    @Test
    @DisplayName("decimals keep their scale")
    void decimals() throws SQLException {
        when(rs.getBigDecimal("price_per_litre")).thenReturn(new BigDecimal("105.50"));

        assertEquals(new BigDecimal("105.50"), Columns.decimal(rs, "price_per_litre"));
    }

    @Test
    @DisplayName("enums map by name; unknown values fail loudly")
    void enums() throws SQLException {
        when(rs.getString("status")).thenReturn("CANCELLED");
        assertEquals(SaleStatus.CANCELLED, Columns.enumValue(rs, "status", SaleStatus.class));

        when(rs.getString("status")).thenReturn("REFUNDED");
        assertThrows(IllegalStateException.class, () -> Columns.enumValue(rs, "status", SaleStatus.class));

        when(rs.getString("status")).thenReturn(null);
        assertNull(Columns.enumValue(rs, "status", SaleStatus.class));
    }
}
