package com.petrolpump.service.tank;

import com.petrolpump.entity.FuelTank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LowStockRankingTest {

    private static FuelTank tank(String number, String threshold, String stock) {
        FuelTank tank = new FuelTank(number, 1, new BigDecimal("50000"), new BigDecimal(threshold));
        tank.applyMovement(new BigDecimal(stock));
        return tank;
    }

    private static List<String> numbers(List<FuelTank> tanks) {
        return tanks.stream().map(FuelTank::tankNumber).toList();
    }

    @Test
    @DisplayName("lowest share of its own threshold first: an empty tank, then 10 %, then 50 %")
    void byShareOfThreshold() {
        FuelTank half = tank("T1", "2000", "1000");          // 50 %
        FuelTank tenth = tank("T2", "20000", "2000");        // 10 %, though it holds more litres than T1
        FuelTank empty = tank("T3", "500", "0");             // 0 %

        assertEquals(List.of("T3", "T2", "T1"), numbers(LowStockRanking.mostUrgent(List.of(half, tenth, empty), 10)));
    }

    @Test
    @DisplayName("ties on the share go to fewer litres, then to the tank number")
    void ties() {
        FuelTank big = tank("T1", "4000", "1000");     // 25 %, 1000 L
        FuelTank small = tank("T2", "2000", "500");    // 25 %, 500 L
        FuelTank twinA = tank("T4", "2000", "500");    // same as T2
        FuelTank twinB = tank("T3", "2000", "500");

        assertEquals(List.of("T2", "T3", "T4", "T1"), numbers(LowStockRanking.mostUrgent(List.of(big, twinA, small, twinB), 10)));
    }

    @Test
    @DisplayName("the ratio is compared exactly: 1/3 vs 333.333/1000 is decided without rounding")
    void exactRatio() {
        FuelTank third = tank("T1", "3", "1");                 // 0.3333...
        FuelTank almost = tank("T2", "1000", "333.333");       // 0.333333

        assertEquals(List.of("T2", "T1"), numbers(LowStockRanking.mostUrgent(List.of(third, almost), 2)));
    }

    @Test
    @DisplayName("top-k by heap equals a full sort cut to k, for many random inputs and limits")
    void topKMatchesSort() {
        Random random = new Random(42);
        for (int round = 0; round < 200; round++) {
            List<FuelTank> tanks = new ArrayList<>();
            int n = random.nextInt(30);
            for (int i = 0; i < n; i++) {
                int threshold = 100 + random.nextInt(5000);
                tanks.add(tank("T" + i, Integer.toString(threshold), Integer.toString(random.nextInt(threshold))));
            }
            int limit = 1 + random.nextInt(10);

            List<FuelTank> expected = tanks.stream().sorted(LowStockRanking.MOST_URGENT_FIRST).limit(limit).toList();
            assertEquals(numbers(expected), numbers(LowStockRanking.mostUrgent(tanks, limit)), "round " + round);
        }
    }

    @Test
    @DisplayName("a limit above the number of candidates returns them all; nothing in, nothing out; limit < 1 is refused")
    void limits() {
        assertEquals(2, LowStockRanking.mostUrgent(List.of(tank("T1", "10", "1"), tank("T2", "10", "2")), 100).size());
        assertTrue(LowStockRanking.mostUrgent(List.of(), 5).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> LowStockRanking.mostUrgent(List.of(), 0));
    }
}
