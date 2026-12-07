package com.petrolpump.repository.jdbc;

import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcTemplatePagingTest {

    private static final SortFields FIELDS = SortFields.builder()
            .allow("name", "name")
            .defaultSort(Sort.by(Sort.Order.asc("name")))
            .build();
    private static final String SELECT = "SELECT id, name FROM fuel_categories WHERE active = ?";
    private static final String COUNT = "SELECT count(*) FROM fuel_categories WHERE active = ?";
    private static final RowMapper<String> NAME = (rs, row) -> rs.getString("name");

    private Connection connection;
    private PreparedStatement pageStatement;
    private PreparedStatement countStatement;
    private ResultSet pageRows;
    private ResultSet countRows;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws SQLException {
        ConnectionProvider provider = mock(ConnectionProvider.class);
        connection = mock(Connection.class);
        pageStatement = mock(PreparedStatement.class);
        countStatement = mock(PreparedStatement.class);
        pageRows = mock(ResultSet.class);
        countRows = mock(ResultSet.class);
        when(provider.acquire()).thenReturn(connection);
        when(connection.prepareStatement(PageSql.paged(SELECT, FIELDS.defaultSort(), FIELDS))).thenReturn(pageStatement);
        when(connection.prepareStatement(COUNT)).thenReturn(countStatement);
        when(pageStatement.executeQuery()).thenReturn(pageRows);
        when(countStatement.executeQuery()).thenReturn(countRows);
        when(countRows.next()).thenReturn(true, false);
        when(countRows.getLong(1)).thenReturn(57L);
        jdbc = new JdbcTemplate(provider);
    }

    /** Stubs the page's result set to return these names, then end of rows. */
    private void rows(String... names) throws SQLException {
        // next(): true for each row, then false. Mockito's thenReturn(first, rest...) needs them split.
        Boolean[] afterFirst = new Boolean[names.length];
        for (int i = 0; i < names.length; i++) {
            afterFirst[i] = i < names.length - 1;
        }
        when(pageRows.next()).thenReturn(names.length > 0, afterFirst);
        if (names.length > 0) {
            when(pageRows.getString("name")).thenReturn(names[0], Arrays.copyOfRange(names, 1, names.length));
        }
    }

    private Page<String> page(int page, int size) {
        return jdbc.queryPage(SELECT, COUNT, NAME, new PageRequest(page, size, FIELDS.defaultSort()), FIELDS, true);
    }

    @Test
    @DisplayName("binds filter parameters, then LIMIT and OFFSET")
    void bindsLimitAndOffset() throws SQLException {
        rows("CNG", "Diesel");

        page(3, 2);

        verify(pageStatement).setBoolean(1, true);
        verify(pageStatement).setInt(2, 2);
        verify(pageStatement).setLong(3, 6L);
    }

    @Test
    @DisplayName("a full page runs the COUNT query with the filter parameters only")
    void fullPageCounts() throws SQLException {
        rows("CNG", "Diesel");

        Page<String> page = page(0, 2);

        assertEquals(List.of("CNG", "Diesel"), page.content());
        assertEquals(57L, page.totalElements());
        verify(countStatement).setBoolean(1, true);
    }

    @Test
    @DisplayName("a short page is the last one: total is derived and COUNT is skipped")
    void shortPageSkipsCount() throws SQLException {
        rows("Petrol");

        Page<String> page = page(2, 20);

        assertEquals(41L, page.totalElements());   // offset 40 + 1 row
        verify(connection, never()).prepareStatement(COUNT);
    }

    @Test
    @DisplayName("an empty page beyond the end must count; an empty first page is simply 0")
    void emptyPages() throws SQLException {
        rows();
        assertEquals(57L, page(10, 20).totalElements());

        rows();
        assertEquals(0L, jdbc.queryPage(SELECT, COUNT, NAME, new PageRequest(0, 20, FIELDS.defaultSort()), FIELDS, true)
                .totalElements());
    }
}
