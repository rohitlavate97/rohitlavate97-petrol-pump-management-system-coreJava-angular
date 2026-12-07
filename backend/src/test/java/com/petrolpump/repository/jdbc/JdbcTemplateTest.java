package com.petrolpump.repository.jdbc;

import com.petrolpump.exception.DataAccessException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.TransientDataAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Every JDBC object is a Mockito mock: each test checks results and resource handling. */
class JdbcTemplateTest {

    record Category(long id, String name, BigDecimal price) {
    }

    private static final RowMapper<Category> MAPPER = (rs, row) ->
            new Category(rs.getLong("id"), rs.getString("name"), rs.getBigDecimal("price_per_litre"));

    private static final String SELECT = "SELECT id, name, price_per_litre FROM fuel_categories WHERE active = ?";

    private ConnectionProvider provider;
    private Connection connection;
    private PreparedStatement statement;
    private ResultSet rows;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws SQLException {
        provider = mock(ConnectionProvider.class);
        connection = mock(Connection.class);
        statement = mock(PreparedStatement.class);
        rows = mock(ResultSet.class);
        when(provider.acquire()).thenReturn(connection);
        when(connection.prepareStatement(SELECT)).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        jdbc = new JdbcTemplate(provider);
    }

    private void twoRows() throws SQLException {
        when(rows.next()).thenReturn(true, true, false);
        when(rows.getLong("id")).thenReturn(1L, 2L);
        when(rows.getString("name")).thenReturn("Petrol", "Diesel");
        when(rows.getBigDecimal("price_per_litre")).thenReturn(new BigDecimal("105.50"), new BigDecimal("92.35"));
    }

    @Test
    @DisplayName("query maps every row, binds parameters and closes everything")
    void query() throws SQLException {
        twoRows();

        List<Category> result = jdbc.query(SELECT, MAPPER, true);

        assertEquals(List.of(new Category(1, "Petrol", new BigDecimal("105.50")),
                new Category(2, "Diesel", new BigDecimal("92.35"))), result);
        verify(statement).setBoolean(1, true);
        verify(rows).close();
        verify(statement).close();
        verify(provider).release(connection);
    }

    @Test
    @DisplayName("queryForOptional: empty, one, or an error for more than one row")
    void queryForOptional() throws SQLException {
        when(rows.next()).thenReturn(false);
        assertEquals(Optional.empty(), jdbc.queryForOptional(SELECT, MAPPER, true));

        twoRows();
        DataAccessException e = assertThrows(DataAccessException.class, () -> jdbc.queryForOptional(SELECT, MAPPER, true));
        assertTrue(e.getMessage().contains("at most one row"));
    }

    @Test
    @DisplayName("queryForObject requires exactly one row")
    void queryForObject() throws SQLException {
        when(rows.next()).thenReturn(false);

        assertThrows(DataAccessException.class, () -> jdbc.queryForObject(SELECT, MAPPER, true));
    }

    @Test
    @DisplayName("update returns the affected row count")
    void update() throws SQLException {
        String sql = "UPDATE fuel_categories SET price_per_litre = ? WHERE id = ?";
        when(connection.prepareStatement(sql)).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(1);

        assertEquals(1, jdbc.update(sql, new BigDecimal("106.00"), 1L));
        verify(statement).setBigDecimal(1, new BigDecimal("106.00"));
        verify(statement).setLong(2, 1L);
        verify(provider).release(connection);
    }

    @Test
    @DisplayName("insertAndReturnId asks the driver for the id column and reads the generated key")
    void insertAndReturnId() throws SQLException {
        String sql = "INSERT INTO fuel_categories (name, code) VALUES (?, ?)";
        ResultSet keys = mock(ResultSet.class);
        when(connection.prepareStatement(sql, new String[] {"id"})).thenReturn(statement);
        when(statement.getGeneratedKeys()).thenReturn(keys);
        when(keys.next()).thenReturn(true);
        when(keys.getLong(1)).thenReturn(42L);

        assertEquals(42L, jdbc.insertAndReturnId(sql, "Petrol", "PETROL"));
        verify(keys).close();
        verify(statement).close();
    }

    @Test
    @DisplayName("batchUpdate binds and adds each parameter set, then executes once")
    void batch() throws SQLException {
        String sql = "INSERT INTO tank_calibrations (tank_id, dip_mm, volume_litres) VALUES (?, ?, ?)";
        when(connection.prepareStatement(sql)).thenReturn(statement);
        when(statement.executeBatch()).thenReturn(new int[] {1, 1});

        int[] counts = jdbc.batchUpdate(sql, List.of(
                new Object[] {1L, new BigDecimal("100"), new BigDecimal("812.500")},
                new Object[] {1L, new BigDecimal("200"), new BigDecimal("1650.000")}));

        assertArrayEquals(new int[] {1, 1}, counts);
        verify(statement, times(2)).addBatch();
        verify(statement, times(1)).executeBatch();
        assertArrayEquals(new int[0], jdbc.batchUpdate(sql, List.of()));
    }

    @Test
    @DisplayName("SQL errors are translated; statement closed and connection released anyway")
    void sqlErrorTranslated() throws SQLException {
        String sql = "INSERT INTO fuel_categories (code) VALUES (?)";
        when(connection.prepareStatement(sql)).thenReturn(statement);
        when(statement.executeUpdate()).thenThrow(new SQLException(
                "ERROR: duplicate key value violates unique constraint \"fuel_categories_code_key\"", "23505"));

        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(sql, "PETROL"));

        assertEquals("fuel_categories_code_key", e.constraint());
        verify(statement).close();
        verify(provider).release(connection);
    }

    @Test
    @DisplayName("an exception from a row mapper propagates and resources are still released")
    void mapperFailure() throws SQLException {
        twoRows();
        IllegalStateException boom = new IllegalStateException("unknown status");

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> jdbc.query(SELECT, (rs, row) -> {
                    throw boom;
                }, true));

        assertSame(boom, thrown);
        verify(rows).close();
        verify(provider).release(connection);
    }

    /** A provider whose release always fails, to exercise the release error paths. */
    private ConnectionProvider failingRelease() {
        return new ConnectionProvider() {
            @Override
            public Connection acquire() {
                return connection;
            }

            @Override
            public void release(Connection released) throws SQLException {
                throw new SQLException("connection reset during return to pool", "08006");
            }
        };
    }

    @Test
    @DisplayName("a release failure after a successful statement is reported")
    void releaseFailureAfterSuccess() throws SQLException {
        String sql = "DELETE FROM fuel_categories WHERE id = ?";
        when(connection.prepareStatement(sql)).thenReturn(statement);
        when(statement.executeUpdate()).thenReturn(1);

        DataAccessException e = assertThrows(DataAccessException.class, () -> new JdbcTemplate(failingRelease()).update(sql, 1L));

        assertTrue(e.getMessage().contains("Releasing the connection"));
    }

    @Test
    @DisplayName("a release failure after a failed statement is suppressed, not hiding the original")
    void releaseFailureAfterFailure() throws SQLException {
        String sql = "DELETE FROM fuel_categories WHERE id = ?";
        when(connection.prepareStatement(sql)).thenReturn(statement);
        when(statement.executeUpdate()).thenThrow(new SQLException("still referenced", "23503"));

        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class,
                () -> new JdbcTemplate(failingRelease()).update(sql, 1L));

        assertEquals(1, e.getSuppressed().length);
        assertTrue(e.getSuppressed()[0].getMessage().contains("Releasing the connection"));
    }

    @Test
    @DisplayName("a connection that cannot be acquired is a translated failure")
    void acquireFailure() throws SQLException {
        when(provider.acquire()).thenThrow(new SQLException("Connection is not available, request timed out after 5000ms", "08001"));

        DataAccessException e = assertThrows(DataAccessException.class, () -> jdbc.query(SELECT, MAPPER, true));

        assertInstanceOf(TransientDataAccessException.class, e);
    }

    @Test
    @DisplayName("SQL summaries are single-line and bounded")
    void summarize() {
        assertEquals("SELECT id FROM t WHERE a = ?", JdbcTemplate.summarize("  SELECT id\n  FROM t\n  WHERE a = ?  "));
        assertTrue(JdbcTemplate.summarize("SELECT " + "x, ".repeat(100) + "y FROM t").endsWith("..."));
    }
}
