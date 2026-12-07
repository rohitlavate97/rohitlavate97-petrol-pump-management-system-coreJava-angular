package com.petrolpump.repository.maintenance;

import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.NozzleMaintenanceLog;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.InMemoryRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.stream.Collectors;

/**
 * In-memory fake of {@link NozzleMaintenanceRepository} enforcing the schema's one-open-log rule
 * ({@code nozzle_maintenance_logs_one_open}).
 */
public class InMemoryNozzleMaintenanceRepository extends InMemoryRepository<NozzleMaintenanceLog>
        implements NozzleMaintenanceRepository {

    private final LongFunction<Long> dispenserOfNozzle;

    public InMemoryNozzleMaintenanceRepository(Clock clock) {
        this(clock, id -> null);
    }

    public InMemoryNozzleMaintenanceRepository(Clock clock, LongFunction<Long> dispenserOfNozzle) {
        super("NozzleMaintenanceLog", NozzleMaintenanceLog::new, Map.of(
                "startedAt", InMemoryRepository.by(NozzleMaintenanceLog::startedAt),
                "completedAt", InMemoryRepository.by(NozzleMaintenanceLog::completedAt),
                "cost", InMemoryRepository.by(NozzleMaintenanceLog::cost),
                "createdAt", InMemoryRepository.by(NozzleMaintenanceLog::createdAt),
                "id", Comparator.comparingLong(NozzleMaintenanceLog::id)), clock);
        this.dispenserOfNozzle = Objects.requireNonNull(dispenserOfNozzle, "dispenserOfNozzle");
    }

    /** Convenience factory wired to an {@link com.petrolpump.repository.nozzle.FuelNozzleRepository}. */
    public static InMemoryNozzleMaintenanceRepository withNozzles(Clock clock,
                                                                  com.petrolpump.repository.nozzle.FuelNozzleRepository nozzles) {
        return new InMemoryNozzleMaintenanceRepository(clock,
                id -> nozzles.findById(id).map(FuelNozzle::dispenserId).orElse(null));
    }

    @Override
    public synchronized NozzleMaintenanceLog save(NozzleMaintenanceLog log) {
        Long self = log.isNew() ? null : log.id();
        if (log.status().isOpen() && findAll().stream()
                .anyMatch(existing -> !existing.id().equals(self) && existing.nozzleId() == log.nozzleId()
                        && existing.status().isOpen())) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE,
                    "nozzle_maintenance_logs_one_open",
                    "duplicate key value violates unique constraint \"nozzle_maintenance_logs_one_open\"", null);
        }
        return super.save(log);
    }

    @Override
    public Optional<NozzleMaintenanceLog> findById(long id) {
        return super.findById(id);
    }

    @Override
    public Optional<NozzleMaintenanceLog> findByIdForUpdate(long id) {
        return super.findById(id);
    }

    @Override
    public Optional<NozzleMaintenanceLog> findOpenByNozzle(long nozzleId) {
        return findAll().stream()
                .filter(log -> log.nozzleId() == nozzleId && log.status().isOpen())
                .findFirst();
    }

    @Override
    public Page<NozzleMaintenanceLog> search(Long nozzleId, Long dispenserId, Instant from, Instant to,
                                             MaintenanceType type, MaintenanceStatus status, PageRequest request) {
        return page(log -> (nozzleId == null || log.nozzleId() == nozzleId)
                && (dispenserId == null || Objects.equals(dispenserId, dispenserOfNozzle.apply(log.nozzleId())))
                && inWindow(log, from, to)
                && (type == null || log.maintenanceType() == type)
                && (status == null || log.status() == status), request);
    }

    @Override
    public NozzleMaintenanceSummary summarizeByNozzle(long nozzleId, Instant from, Instant to) {
        List<NozzleMaintenanceLog> matching = findAll().stream()
                .filter(log -> log.nozzleId() == nozzleId && inWindow(log, from, to))
                .toList();
        return summarize(nozzleId, matching);
    }

    @Override
    public List<NozzleMaintenanceSummary> summarizeAcrossNozzles(Long dispenserId, Instant from, Instant to) {
        return findAll().stream()
                .filter(log -> (dispenserId == null || Objects.equals(dispenserId, dispenserOfNozzle.apply(log.nozzleId())))
                        && inWindow(log, from, to))
                .collect(Collectors.groupingBy(NozzleMaintenanceLog::nozzleId))
                .entrySet().stream()
                .map(entry -> summarize(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(NozzleMaintenanceSummary::totalCost).reversed()
                        .thenComparing(Comparator.comparing(NozzleMaintenanceSummary::totalDuration).reversed())
                        .thenComparingLong(NozzleMaintenanceSummary::nozzleId))
                .toList();
    }

    private static boolean inWindow(NozzleMaintenanceLog log, Instant from, Instant to) {
        return (from == null || !log.startedAt().isBefore(from))
                && (to == null || log.startedAt().isBefore(to));
    }

    private static NozzleMaintenanceSummary summarize(long nozzleId, List<NozzleMaintenanceLog> logs) {
        long completed = 0;
        long inProgress = 0;
        long cancelled = 0;
        Duration totalDuration = Duration.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        for (NozzleMaintenanceLog log : logs) {
            switch (log.status()) {
                case COMPLETED -> {
                    completed++;
                    totalDuration = totalDuration.plus(log.duration());
                    totalCost = totalCost.add(log.cost());
                }
                case IN_PROGRESS -> inProgress++;
                case CANCELLED -> cancelled++;
            }
        }
        return new NozzleMaintenanceSummary(nozzleId, completed, inProgress, cancelled, totalDuration, totalCost);
    }
}
