package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.CalibrationRequests;
import com.petrolpump.dto.tank.CalibrationResponses;
import com.petrolpump.entity.CalibrationChart;
import com.petrolpump.entity.CalibrationPoint;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.tank.FuelTankRepository;
import com.petrolpump.repository.tank.TankCalibrationRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.validation.FieldError;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Default {@link TankCalibrationService}.
 *
 * <p>Replacing a chart locks the tank row first. Without it, two concurrent replaces could
 * interleave: under READ COMMITTED the second transaction's DELETE only removes the rows its
 * statement saw, not the first transaction's freshly inserted ones - leaving a unique-key
 * violation or a chart mixing both versions.
 */
public final class DefaultTankCalibrationService implements TankCalibrationService {

    private final FuelTankRepository tanks;
    private final TankCalibrationRepository calibrations;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;

    public DefaultTankCalibrationService(FuelTankRepository tanks, TankCalibrationRepository calibrations,
                                         TransactionOperations transactions, AuditLogger auditLogger) {
        this.tanks = Objects.requireNonNull(tanks, "tanks");
        this.calibrations = Objects.requireNonNull(calibrations, "calibrations");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
    }

    @Override
    public CalibrationResponses.Chart chart(long tankId) {
        FuelTank tank = tanks.findById(tankId).orElseThrow(() -> new ResourceNotFoundException("FuelTank", tankId));
        return respond(tank, calibrations.findByTank(tankId));
    }

    @Override
    public CalibrationResponses.Chart replace(AuthenticatedUser actor, long tankId, CalibrationRequests.Replace request,
                                              RequestMetadata metadata) {
        List<CalibrationPoint> points = request.points().stream()
                .map(point -> new CalibrationPoint(point.dipMm(), point.volumeLitres()))
                .toList();
        CalibrationChart chart;
        try {
            chart = new CalibrationChart(points);
        } catch (IllegalArgumentException e) {
            throw invalid("points", e.getMessage());
        }
        return transactions.inTransaction(() -> {
            FuelTank tank = tanks.findByIdForUpdate(tankId).orElseThrow(() -> new ResourceNotFoundException("FuelTank", tankId));
            if (chart.maxVolumeLitres().compareTo(tank.capacityLitres()) > 0) {
                throw invalid("points", "the largest volume (" + chart.maxVolumeLitres() + " L) exceeds the tank's capacity of "
                        + tank.capacityLitres() + " L");
            }
            calibrations.replace(tankId, chart.points());
            auditLogger.record(new AuditEvent("TANK_CALIBRATION_REPLACED", "FuelTank", tankId, actor.userId(), Map.of(
                    "points", chart.points().size(), "maxDipMm", chart.maxDipMm(), "maxVolumeLitres", chart.maxVolumeLitres()),
                    metadata));
            return respond(tank, chart.points());
        });
    }

    @Override
    public CalibrationResponses.Volume volumeAt(long tankId, BigDecimal dipMm) {
        FuelTank tank = tanks.findById(tankId).orElseThrow(() -> new ResourceNotFoundException("FuelTank", tankId));
        List<CalibrationPoint> points = calibrations.findByTank(tankId);
        if (points.isEmpty()) {
            throw new BusinessRuleException("CALIBRATION_MISSING", "Tank " + tank.tankNumber() + " has no calibration chart yet");
        }
        try {
            CalibrationChart.Conversion conversion = new CalibrationChart(points).volumeAt(dipMm);
            return new CalibrationResponses.Volume(tankId, conversion.dipMm(), conversion.volumeLitres(), conversion.interpolated());
        } catch (IllegalArgumentException e) {
            throw invalid("dipMm", e.getMessage());
        }
    }

    private static CalibrationResponses.Chart respond(FuelTank tank, List<CalibrationPoint> points) {
        List<CalibrationResponses.Point> rows = points.stream()
                .map(point -> new CalibrationResponses.Point(point.dipMm(), point.volumeLitres()))
                .toList();
        CalibrationPoint last = points.isEmpty() ? null : points.get(points.size() - 1);
        return new CalibrationResponses.Chart(tank.id(), tank.tankNumber(), tank.capacityLitres(), rows,
                last == null ? null : last.dipMm(), last == null ? null : last.volumeLitres());
    }

    private static ValidationException invalid(String field, String message) {
        return new ValidationException(List.of(new FieldError(field, message, null)));
    }
}
