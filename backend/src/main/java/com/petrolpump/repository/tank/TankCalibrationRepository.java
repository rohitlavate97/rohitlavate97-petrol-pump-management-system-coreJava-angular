package com.petrolpump.repository.tank;

import com.petrolpump.entity.CalibrationPoint;

import java.util.List;

/** Calibration charts, stored one row per point. */
public interface TankCalibrationRepository {

    /** The tank's chart points ordered by dip; empty if it has no chart. */
    List<CalibrationPoint> findByTank(long tankId);

    /**
     * Replaces the tank's whole chart. Call inside a transaction so readers never see half a chart.
     */
    void replace(long tankId, List<CalibrationPoint> points);
}
