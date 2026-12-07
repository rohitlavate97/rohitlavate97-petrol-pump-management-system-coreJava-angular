package com.petrolpump.repository.tank;

import com.petrolpump.entity.CalibrationPoint;
import com.petrolpump.repository.jdbc.Columns;
import com.petrolpump.repository.jdbc.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** JDBC implementation of {@link TankCalibrationRepository}. */
public final class JdbcTankCalibrationRepository implements TankCalibrationRepository {

    private final JdbcTemplate jdbc;

    public JdbcTankCalibrationRepository(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
    }

    @Override
    public List<CalibrationPoint> findByTank(long tankId) {
        return jdbc.query("SELECT dip_mm, volume_litres FROM tank_calibrations WHERE tank_id = ? ORDER BY dip_mm",
                (rs, row) -> new CalibrationPoint(Columns.decimal(rs, "dip_mm"), Columns.decimal(rs, "volume_litres")), tankId);
    }

    /** Delete, then one JDBC batch for all points: one round trip instead of one per row. */
    @Override
    public void replace(long tankId, List<CalibrationPoint> points) {
        jdbc.update("DELETE FROM tank_calibrations WHERE tank_id = ?", tankId);
        List<Object[]> rows = new ArrayList<>(points.size());
        for (CalibrationPoint point : points) {
            rows.add(new Object[] {tankId, point.dipMm(), point.volumeLitres()});
        }
        jdbc.batchUpdate("INSERT INTO tank_calibrations (tank_id, dip_mm, volume_litres) VALUES (?, ?, ?)", rows);
    }
}
