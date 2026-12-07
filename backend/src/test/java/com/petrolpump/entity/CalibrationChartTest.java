package com.petrolpump.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalibrationChartTest {

    private static CalibrationPoint p(String dip, String volume) {
        return new CalibrationPoint(new BigDecimal(dip), new BigDecimal(volume));
    }

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    /** A small chart, deliberately given out of order. */
    private static final CalibrationChart CHART = new CalibrationChart(List.of(
            p("1000", "9000"), p("0", "0"), p("500", "4000"), p("2000", "20000")));

    @Test
    @DisplayName("exact rows are returned as is; points come back sorted by dip")
    void exact() {
        CalibrationChart.Conversion at500 = CHART.volumeAt(d("500"));

        assertEquals(d("4000.000"), at500.volumeLitres());
        assertFalse(at500.interpolated());
        assertEquals(List.of(d("0.0"), d("500.0"), d("1000.0"), d("2000.0")),
                CHART.points().stream().map(CalibrationPoint::dipMm).toList());
        assertEquals(d("20000.000"), CHART.maxVolumeLitres());
    }

    @Test
    @DisplayName("between rows the volume is interpolated linearly")
    void interpolation() {
        // 750 mm is halfway between 500 (4000 L) and 1000 (9000 L).
        assertEquals(d("6500.000"), CHART.volumeAt(d("750")).volumeLitres());
        assertTrue(CHART.volumeAt(d("750")).interpolated());
        // 1500.5 mm: 9000 + 500.5 * 11000 / 1000 = 14505.5
        assertEquals(d("14505.500"), CHART.volumeAt(d("1500.5")).volumeLitres());
    }

    @Test
    @DisplayName("the only rounding is the final division, to millilitres")
    void rounding() {
        CalibrationChart thirds = new CalibrationChart(List.of(p("0", "0"), p("3", "1")));

        assertEquals(d("0.333"), thirds.volumeAt(d("1")).volumeLitres());
        assertEquals(d("0.667"), thirds.volumeAt(d("2")).volumeLitres());
    }

    @Test
    @DisplayName("dips outside the chart are refused, never extrapolated")
    void outOfRange() {
        assertThrows(IllegalArgumentException.class, () -> CHART.volumeAt(d("2000.1")));
        CalibrationChart fromTen = new CalibrationChart(List.of(p("10", "50"), p("20", "100")));
        assertThrows(IllegalArgumentException.class, () -> fromTen.volumeAt(d("5")));
    }

    @Test
    @DisplayName("invalid charts can't be built")
    void invalid() {
        assertThrows(IllegalArgumentException.class, () -> new CalibrationChart(List.of(p("0", "0"))), "one point");
        assertThrows(IllegalArgumentException.class, () -> new CalibrationChart(List.of(p("0", "0"), p("100", "500"), p("200", "500"))),
                "volume not increasing");
        assertThrows(IllegalArgumentException.class, () -> new CalibrationChart(List.of(p("0", "10"), p("100", "5"))),
                "volume decreasing");
        assertThrows(IllegalArgumentException.class, () -> p("-1", "0"));
        assertThrows(IllegalArgumentException.class, () -> p("10.05", "0"), "dip with two decimals");
    }

    @Test
    @DisplayName("100 and 100.0 are the same dip: TreeMap compares BigDecimal with compareTo, HashMap with equals")
    void sameDipDifferentScale() {
        Map<BigDecimal, String> hash = new HashMap<>();
        hash.put(d("100"), "a");
        hash.put(d("100.0"), "b");
        Map<BigDecimal, String> tree = new TreeMap<>(hash);

        assertEquals(2, hash.size(), "HashMap keeps both: BigDecimal.equals compares scale");
        assertEquals(1, tree.size(), "TreeMap merges them: compareTo ignores scale");
        assertThrows(IllegalArgumentException.class, () -> new CalibrationChart(List.of(
                new CalibrationPoint(d("100"), d("1")), new CalibrationPoint(d("0"), d("0")), new CalibrationPoint(d("100.0"), d("2")))));
    }
}
