package com.petrolpump.service.tank;

import com.petrolpump.entity.FuelTank;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Orders low-stock tanks by urgency and picks the most urgent few.
 *
 * <p>Urgency is how much of its own threshold a tank still holds: stock / threshold, lowest first
 * (an empty tank is 0, the most urgent). The ratio is compared by cross-multiplying
 * ({@code a.stock * b.threshold} vs {@code b.stock * a.threshold}), which is exact - no division,
 * no rounding. Ties go to the tank with fewer litres, then to the tank number for a stable order.
 * Sales-based "days of cover" can refine this once sales exist (Phase 13).
 */
public final class LowStockRanking {

    /** Most urgent first. Only meaningful for tanks with a positive threshold (all low-stock tanks have one). */
    public static final Comparator<FuelTank> MOST_URGENT_FIRST = ((Comparator<FuelTank>) (a, b) ->
            a.currentStockLitres().multiply(b.minThresholdLitres())
                    .compareTo(b.currentStockLitres().multiply(a.minThresholdLitres())))
            .thenComparing(FuelTank::currentStockLitres)
            .thenComparing(FuelTank::tankNumber);

    private LowStockRanking() {
        throw new AssertionError("Utility class");
    }

    /**
     * The {@code limit} most urgent tanks, most urgent first.
     *
     * <p>A bounded max-heap: the {@link PriorityQueue} is ordered least urgent first, so its head is
     * the tank to drop whenever it grows past {@code limit}. That is O(n log k) time and O(k) memory
     * instead of sorting all n candidates - the classic top-k pattern.
     */
    public static List<FuelTank> mostUrgent(Collection<FuelTank> candidates, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be at least 1");
        }
        PriorityQueue<FuelTank> heap = new PriorityQueue<>(Math.min(limit, Math.max(1, candidates.size())) + 1,
                MOST_URGENT_FIRST.reversed());
        for (FuelTank tank : candidates) {
            heap.offer(tank);
            if (heap.size() > limit) {
                heap.poll();   // the least urgent of the k + 1
            }
        }
        List<FuelTank> result = new ArrayList<>(heap.size());
        while (!heap.isEmpty()) {
            result.add(heap.poll());   // least urgent first ...
        }
        Collections.reverse(result);   // ... so reverse
        return result;
    }
}
