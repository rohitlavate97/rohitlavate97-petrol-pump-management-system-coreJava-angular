package com.petrolpump.repository.tank;

import com.petrolpump.entity.CalibrationPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Semantics on the fake; the SQL version runs in the PostgreSQL test. */
class TankCalibrationRepositoryTest {

    private static CalibrationPoint p(String dip, String volume) {
        return new CalibrationPoint(new BigDecimal(dip), new BigDecimal(volume));
    }

    @Test
    @DisplayName("replace swaps the whole chart; reads come back ordered by dip; other tanks are untouched")
    void replace() {
        InMemoryTankCalibrationRepository charts = new InMemoryTankCalibrationRepository();
        charts.replace(1, List.of(p("100", "500"), p("0", "0")));
        charts.replace(2, List.of(p("0", "0"), p("50", "10")));

        charts.replace(1, List.of(p("0", "0"), p("200", "900"), p("100", "400")));

        assertEquals(List.of(p("0", "0"), p("100", "400"), p("200", "900")), charts.findByTank(1));
        assertEquals(2, charts.findByTank(2).size());
        assertTrue(charts.findByTank(3).isEmpty());
    }
}
