package com.petrolpump.repository.maintenance;

import com.petrolpump.entity.NozzleMaintenanceLog;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Repository semantics on the in-memory fake; SQL behaviour is verified in {@code NozzleMaintenancePostgresTest}. */
class NozzleMaintenanceRepositoryTest {

    private static final Instant BASE = Instant.parse("2026-12-01T04:00:00Z");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, NozzleMaintenanceRepository.SORT_FIELDS.defaultSort());
    private static final Map<Long, Long> NOZZLE_DISPENSERS = Map.of(1L, 10L, 2L, 10L, 3L, 20L);

    private final InMemoryNozzleMaintenanceRepository repo = new InMemoryNozzleMaintenanceRepository(
            Clock.systemUTC(), NOZZLE_DISPENSERS::get);

    private NozzleMaintenanceLog start(long nozzleId, MaintenanceType type, int hoursOffset) {
        return repo.save(new NozzleMaintenanceLog(nozzleId, type, "Work " + type, BASE.plusSeconds(hoursOffset * 3600L), "Tech", 7));
    }

    private NozzleMaintenanceLog finish(NozzleMaintenanceLog log, int minutes, String cost) {
        log.complete(new BigDecimal(cost), log.startedAt().plusSeconds(minutes * 60L), null, null, 7);
        return repo.save(log);
    }

    @Test
    @DisplayName("at most one IN_PROGRESS log per nozzle, using the schema's index name")
    void oneOpenPerNozzle() {
        NozzleMaintenanceLog first = start(1, MaintenanceType.REPAIR, 0);

        assertEquals("nozzle_maintenance_logs_one_open", assertThrows(DataIntegrityViolationException.class,
                () -> start(1, MaintenanceType.CALIBRATION, 1)).constraint());
        assertEquals(first.id(), repo.findOpenByNozzle(1).orElseThrow().id());

        finish(first, 45, "300");
        assertTrue(repo.findOpenByNozzle(1).isEmpty());
        start(1, MaintenanceType.INSPECTION, 2);
        start(2, MaintenanceType.REPAIR, 0);
    }

    @Test
    @DisplayName("search filters by nozzle, dispenser, window [from, to), type and status")
    void search() {
        NozzleMaintenanceLog n1Old = finish(start(1, MaintenanceType.REPAIR, 0), 30, "500");
        NozzleMaintenanceLog n1New = start(1, MaintenanceType.CALIBRATION, 24);
        NozzleMaintenanceLog n3 = finish(start(3, MaintenanceType.CLEANING, 48), 20, "150");

        assertEquals(List.of(n3.id(), n1New.id(), n1Old.id()),
                repo.search(null, null, null, null, null, null, DEFAULT).content().stream().map(NozzleMaintenanceLog::id).toList());
        assertEquals(List.of(n1New.id(), n1Old.id()),
                repo.search(null, 10L, null, null, null, null, DEFAULT).content().stream().map(NozzleMaintenanceLog::id).toList());
        assertEquals(List.of(n1New.id()),
                repo.search(1L, null, BASE.plusSeconds(24 * 3600L), BASE.plusSeconds(48 * 3600L),
                        MaintenanceType.CALIBRATION, MaintenanceStatus.IN_PROGRESS, DEFAULT)
                        .content().stream().map(NozzleMaintenanceLog::id).toList());
        assertEquals(List.of(n1Old.id(), n1New.id(), n3.id()),
                repo.search(null, null, null, null, null, null,
                        new PageRequest(0, 20, Sort.by(Sort.Order.asc("startedAt"))))
                        .content().stream().map(NozzleMaintenanceLog::id).toList());
    }

    @Test
    @DisplayName("summaries total completed durations and costs per nozzle and exclude open/cancelled logs")
    void summaries() {
        finish(start(1, MaintenanceType.REPAIR, 0), 45, "500.50");
        finish(start(1, MaintenanceType.CALIBRATION, 10), 30, "200.25");
        NozzleMaintenanceLog cancelled = start(1, MaintenanceType.INSPECTION, 20);
        cancelled.cancel(cancelled.startedAt().plusSeconds(600), "Mistake", 7);
        repo.save(cancelled);
        start(1, MaintenanceType.CLEANING, 30);
        finish(start(3, MaintenanceType.REPLACEMENT, 5), 90, "1200.00");

        NozzleMaintenanceSummary n1 = repo.summarizeByNozzle(1, null, null);
        assertEquals(2, n1.completedCount());
        assertEquals(1, n1.inProgressCount());
        assertEquals(1, n1.cancelledCount());
        assertEquals(Duration.ofMinutes(75), n1.totalDuration());
        assertEquals(new BigDecimal("700.75"), n1.totalCost());

        assertEquals(Duration.ZERO, repo.summarizeByNozzle(2, null, null).totalDuration());
        assertEquals(new BigDecimal("0.00"), repo.summarizeByNozzle(2, null, null).totalCost());

        List<NozzleMaintenanceSummary> across = repo.summarizeAcrossNozzles(null, null, null);
        assertEquals(List.of(3L, 1L), across.stream().map(NozzleMaintenanceSummary::nozzleId).toList());
        assertEquals(List.of(1L), repo.summarizeAcrossNozzles(10L, null, null).stream()
                .map(NozzleMaintenanceSummary::nozzleId).toList());
    }
}
