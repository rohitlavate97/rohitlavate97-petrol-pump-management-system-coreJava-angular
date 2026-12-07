package com.petrolpump.repository.tank;

import com.petrolpump.entity.CalibrationPoint;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Test fake: one immutable list per tank, swapped atomically. */
public final class InMemoryTankCalibrationRepository implements TankCalibrationRepository {

    private final Map<Long, List<CalibrationPoint>> charts = new ConcurrentHashMap<>();

    @Override
    public List<CalibrationPoint> findByTank(long tankId) {
        return charts.getOrDefault(tankId, List.of());
    }

    @Override
    public void replace(long tankId, List<CalibrationPoint> points) {
        charts.put(tankId, points.stream().sorted(Comparator.comparing(CalibrationPoint::dipMm)).toList());
    }
}
