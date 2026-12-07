package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.CalibrationRequests;
import com.petrolpump.dto.tank.CalibrationResponses;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryTankCalibrationRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.RecordingAuditLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultTankCalibrationServiceTest {

    private static final AuthenticatedUser MANAGER = new AuthenticatedUser(5, "manager", Set.of(RoleCode.MANAGER));
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "203.0.113.9", "test");

    private InMemoryTankCalibrationRepository calibrations;
    private RecordingAuditLogger audit;
    private DefaultTankCalibrationService service;
    private long tankId;

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static CalibrationRequests.Point p(String dip, String volume) {
        return new CalibrationRequests.Point(d(dip), d(volume));
    }

    @BeforeEach
    void setUp() {
        InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(Clock.systemUTC());
        tankId = tanks.save(new FuelTank("T1", 1, d("20000"), d("2000"))).id();
        calibrations = new InMemoryTankCalibrationRepository();
        audit = new RecordingAuditLogger();
        service = new DefaultTankCalibrationService(tanks, calibrations, TransactionOperations.passThrough(), audit);
    }

    private CalibrationResponses.Chart replace(CalibrationRequests.Point... points) {
        return service.replace(MANAGER, tankId, new CalibrationRequests.Replace(List.of(points)), METADATA);
    }

    @Test
    @DisplayName("a tank without a chart shows no points; conversions are 409 CALIBRATION_MISSING")
    void noChart() {
        CalibrationResponses.Chart chart = service.chart(tankId);

        assertTrue(chart.points().isEmpty());
        assertNull(chart.maxDipMm());
        assertEquals("CALIBRATION_MISSING",
                assertThrows(BusinessRuleException.class, () -> service.volumeAt(tankId, d("10"))).errorCode());
    }

    @Test
    @DisplayName("replace stores the chart sorted, audits it, and conversions interpolate")
    void replaceAndConvert() {
        CalibrationResponses.Chart chart = replace(p("2000", "20000"), p("0", "0"), p("1000", "9000"));

        assertEquals(List.of(d("0.0"), d("1000.0"), d("2000.0")), chart.points().stream().map(CalibrationResponses.Point::dipMm).toList());
        assertEquals(d("20000.000"), chart.maxVolumeLitres());
        assertEquals("TANK_CALIBRATION_REPLACED", audit.events().get(0).action());
        CalibrationResponses.Volume volume = service.volumeAt(tankId, d("500"));
        assertEquals(d("4500.000"), volume.volumeLitres());
        assertTrue(volume.interpolated());
        assertFalse(service.volumeAt(tankId, d("1000")).interpolated());
    }

    @Test
    @DisplayName("a second replace swaps the whole chart")
    void replaceAgain() {
        replace(p("0", "0"), p("1000", "9000"), p("2000", "20000"));

        replace(p("0", "0"), p("1500", "15000"));

        assertEquals(2, service.chart(tankId).points().size());
    }

    @Test
    @DisplayName("broken charts are 422 on 'points' and leave the old chart untouched")
    void invalidCharts() {
        replace(p("0", "0"), p("1000", "9000"));

        ValidationException decreasing = assertThrows(ValidationException.class, () -> replace(p("0", "10"), p("100", "5")));
        ValidationException tooLarge = assertThrows(ValidationException.class, () -> replace(p("0", "0"), p("3000", "20000.001")));

        assertEquals("points", decreasing.fieldErrors().get(0).field());
        assertTrue(tooLarge.fieldErrors().get(0).message().contains("capacity"), tooLarge.fieldErrors().get(0).message());
        assertEquals(2, service.chart(tankId).points().size(), "the previous chart survives");
    }

    @Test
    @DisplayName("dips outside the chart are 422 on dipMm; unknown tanks are 404")
    void outOfRangeAndUnknown() {
        replace(p("100", "500"), p("1000", "9000"));

        assertEquals("dipMm", assertThrows(ValidationException.class, () -> service.volumeAt(tankId, d("50"))).fieldErrors().get(0).field());
        assertThrows(ResourceNotFoundException.class, () -> service.chart(999));
        assertThrows(ResourceNotFoundException.class, () -> service.replace(MANAGER, 999,
                new CalibrationRequests.Replace(List.of(p("0", "0"), p("1", "1"))), METADATA));
    }
}
