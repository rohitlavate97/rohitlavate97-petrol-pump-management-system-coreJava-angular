package com.petrolpump.repository.reading;

import com.petrolpump.entity.Shift;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;
import com.petrolpump.repository.jdbc.RowMapper;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link ShiftRepository}. */
public final class JdbcShiftRepository implements ShiftRepository {

    private static final String COLUMNS = "id, name, start_time, end_time, crosses_midnight, grace_minutes";
    private static final RowMapper<Shift> ROW = (rs, row) -> new Shift(rs.getLong("id"), rs.getString("name"),
            Columns.localTime(rs, "start_time"), Columns.localTime(rs, "end_time"), rs.getBoolean("crosses_midnight"),
            rs.getInt("grace_minutes"));

    private final JdbcTemplate jdbc;

    public JdbcShiftRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public Optional<Shift> findById(long id) {
        return jdbc.queryForOptional("SELECT " + COLUMNS + " FROM shifts WHERE id = ?", ROW, id);
    }

    @Override
    public List<Shift> findAll() {
        return jdbc.query("SELECT " + COLUMNS + " FROM shifts ORDER BY start_time, id", ROW);
    }
}
