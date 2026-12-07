package com.petrolpump.service.maintenance;

import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceResponse;
import com.petrolpump.dto.maintenance.NozzleMaintenanceSummaryResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.NozzleMaintenanceLog;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.mapper.NozzleMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.DispenserRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.maintenance.NozzleMaintenanceRepository;
import com.petrolpump.repository.maintenance.NozzleMaintenanceSummary;
import com.petrolpump.repository.nozzle.FuelNozzleRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Default {@link NozzleMaintenanceService}.
 *
 * <p><b>Lock order.</b> Every write locks the nozzle row before touching maintenance rows (nozzle,
 * then maintenance log). That matches {@code DefaultNozzleService} and
 * {@code DefaultMeterReadingService}, so starting maintenance and opening a shift reading serialize
 * on the nozzle lock and can never deadlock or interleave.
 */
public final class DefaultNozzleMaintenanceService implements NozzleMaintenanceService {

    private final NozzleMaintenanceRepository maintenanceLogs;
    private final FuelNozzleRepository nozzles;
    private final DispenserRepository dispensers;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultNozzleMaintenanceService(NozzleMaintenanceRepository maintenanceLogs, FuelNozzleRepository nozzles,
                                           DispenserRepository dispensers, TransactionOperations transactions,
                                           AuditLogger auditLogger, Clock clock) {
        this.maintenanceLogs = Objects.requireNonNull(maintenanceLogs, "maintenanceLogs");
        this.nozzles = Objects.requireNonNull(nozzles, "nozzles");
        this.dispensers = Objects.requireNonNull(dispensers, "dispensers");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public NozzleMaintenanceResponse start(AuthenticatedUser actor, long nozzleId, NozzleMaintenanceRequests.Start request,
                                           RequestMetadata metadata) {
        MaintenanceType type = MaintenanceType.valueOf(request.maintenanceType());
        Instant startedAt = request.startedAt() != null ? request.startedAt().truncatedTo(ChronoUnit.MICROS) : now();
        return transactions.inTransaction(() -> {
            FuelNozzle nozzle = lockNozzle(nozzleId);
            String label = labelOf(nozzle);
            if (nozzles.hasOpenReading(nozzleId)) {
                throw new BusinessRuleException("READING_OPEN", "Nozzle " + label
                        + " has an open meter reading; close it before starting maintenance");
            }
            Optional<NozzleMaintenanceLog> open = maintenanceLogs.findOpenByNozzle(nozzleId);
            if (open.isPresent()) {
                throw alreadyOpen(label, open.get().id());
            }
            NozzleStatus previousStatus = nozzle.status();
            if (previousStatus != NozzleStatus.MAINTENANCE) {
                nozzle.changeStatus(NozzleStatus.MAINTENANCE);
                nozzles.save(nozzle);
            }
            NozzleMaintenanceLog log = new NozzleMaintenanceLog(nozzleId, type, request.description(), startedAt,
                    request.performedBy(), actor.userId());
            NozzleMaintenanceLog saved = saveNew(label, log);

            Map<String, Object> details = new LinkedHashMap<>();
            details.put("nozzle", label);
            details.put("nozzleId", nozzleId);
            details.put("maintenanceType", type.name());
            details.put("startedAt", saved.startedAt().toString());
            details.put("previousNozzleStatus", previousStatus.name());
            details.put("newNozzleStatus", NozzleStatus.MAINTENANCE.name());
            if (saved.performedBy() != null) {
                details.put("performedBy", saved.performedBy());
            }
            auditLogger.record(new AuditEvent("NOZZLE_MAINTENANCE_STARTED", "NozzleMaintenanceLog", saved.id(),
                    actor.userId(), details, metadata));
            return new Views().toResponse(saved);
        });
    }

    @Override
    public NozzleMaintenanceResponse complete(AuthenticatedUser actor, long maintenanceId,
                                              NozzleMaintenanceRequests.Complete request, RequestMetadata metadata) {
        long nozzleId = maintenanceLogs.findById(maintenanceId).orElseThrow(() -> notFound(maintenanceId)).nozzleId();
        Instant completedAt = request.completedAt() != null ? request.completedAt().truncatedTo(ChronoUnit.MICROS) : now();
        boolean returnToService = request.returnToService() == null || request.returnToService();
        return transactions.inTransaction(() -> {
            FuelNozzle nozzle = lockNozzle(nozzleId);                                                  // lock 1: nozzle
            NozzleMaintenanceLog log = maintenanceLogs.findByIdForUpdate(maintenanceId)
                    .orElseThrow(() -> notFound(maintenanceId));                                       // lock 2: log
            if (!log.status().canTransitionTo(MaintenanceStatus.COMPLETED)) {
                throw notOpen(log);
            }
            if (completedAt.isBefore(log.startedAt())) {
                throw timeBeforeStart("Completion", completedAt, log.startedAt());
            }
            log.complete(request.cost(), completedAt, request.performedBy(), request.notes(), actor.userId());
            NozzleMaintenanceLog saved = maintenanceLogs.save(log);
            if (returnToService && nozzle.status() != NozzleStatus.ACTIVE) {
                nozzle.changeStatus(NozzleStatus.ACTIVE);
                nozzles.save(nozzle);
            }
            String label = labelOf(nozzle);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("nozzle", label);
            details.put("nozzleId", nozzleId);
            details.put("maintenanceType", saved.maintenanceType().name());
            details.put("completedAt", saved.completedAt().toString());
            details.put("durationMinutes", saved.duration().toMinutes());
            details.put("cost", saved.cost());
            details.put("nozzleStatus", nozzle.status().name());
            if (saved.performedBy() != null) {
                details.put("performedBy", saved.performedBy());
            }
            auditLogger.record(new AuditEvent("NOZZLE_MAINTENANCE_COMPLETED", "NozzleMaintenanceLog", maintenanceId,
                    actor.userId(), details, metadata));
            return new Views().toResponse(saved);
        });
    }

    @Override
    public NozzleMaintenanceResponse cancel(AuthenticatedUser actor, long maintenanceId,
                                            NozzleMaintenanceRequests.Cancel request, RequestMetadata metadata) {
        long nozzleId = maintenanceLogs.findById(maintenanceId).orElseThrow(() -> notFound(maintenanceId)).nozzleId();
        Instant cancelledAt = now();
        boolean returnToService = request.returnToService() == null || request.returnToService();
        return transactions.inTransaction(() -> {
            FuelNozzle nozzle = lockNozzle(nozzleId);                                                  // lock 1: nozzle
            NozzleMaintenanceLog log = maintenanceLogs.findByIdForUpdate(maintenanceId)
                    .orElseThrow(() -> notFound(maintenanceId));                                       // lock 2: log
            if (!log.status().canTransitionTo(MaintenanceStatus.CANCELLED)) {
                throw notOpen(log);
            }
            if (cancelledAt.isBefore(log.startedAt())) {
                throw timeBeforeStart("Cancellation", cancelledAt, log.startedAt());
            }
            log.cancel(cancelledAt, request.reason(), actor.userId());
            NozzleMaintenanceLog saved = maintenanceLogs.save(log);
            if (returnToService && nozzle.status() != NozzleStatus.ACTIVE) {
                nozzle.changeStatus(NozzleStatus.ACTIVE);
                nozzles.save(nozzle);
            }
            String label = labelOf(nozzle);
            auditLogger.record(new AuditEvent("NOZZLE_MAINTENANCE_CANCELLED", "NozzleMaintenanceLog", maintenanceId,
                    actor.userId(), Map.of("nozzle", label, "nozzleId", nozzleId,
                            "maintenanceType", saved.maintenanceType().name(),
                            "cancelledAt", saved.cancelledAt().toString(),
                            "reason", saved.notes(),
                            "nozzleStatus", nozzle.status().name()), metadata));
            return new Views().toResponse(saved);
        });
    }

    @Override
    public NozzleMaintenanceResponse get(long maintenanceId) {
        return new Views().toResponse(maintenanceLogs.findById(maintenanceId).orElseThrow(() -> notFound(maintenanceId)));
    }

    @Override
    public Page<NozzleMaintenanceResponse> forNozzle(long nozzleId, LocalDate from, LocalDate to, MaintenanceType type,
                                                     MaintenanceStatus status, PageRequest request) {
        requireNozzle(nozzleId);
        return search(nozzleId, null, from, to, type, status, request);
    }

    @Override
    public Page<NozzleMaintenanceResponse> search(Long nozzleId, Long dispenserId, LocalDate from, LocalDate to,
                                                  MaintenanceType type, MaintenanceStatus status, PageRequest request) {
        requireRange(from, to);
        Views views = new Views();
        return maintenanceLogs.search(nozzleId, dispenserId, startOf(from), endExclusiveOf(to), type, status, request)
                .map(views::toResponse);
    }

    @Override
    public NozzleMaintenanceSummaryResponse summarizeNozzle(long nozzleId, LocalDate from, LocalDate to) {
        requireRange(from, to);
        requireNozzle(nozzleId);
        return new Views().toSummaryResponse(
                maintenanceLogs.summarizeByNozzle(nozzleId, startOf(from), endExclusiveOf(to)));
    }

    @Override
    public List<NozzleMaintenanceSummaryResponse> summarizeAcrossNozzles(Long dispenserId, LocalDate from, LocalDate to) {
        requireRange(from, to);
        Views views = new Views();
        return maintenanceLogs.summarizeAcrossNozzles(dispenserId, startOf(from), endExclusiveOf(to)).stream()
                .map(views::toSummaryResponse)
                .toList();
    }

    private NozzleMaintenanceLog saveNew(String label, NozzleMaintenanceLog log) {
        try {
            return maintenanceLogs.save(log);
        } catch (DataIntegrityViolationException e) {
            if ("nozzle_maintenance_logs_one_open".equals(e.constraint())) {
                throw alreadyOpen(label, null);
            }
            throw e;
        }
    }

    private FuelNozzle lockNozzle(long nozzleId) {
        return nozzles.findByIdForUpdate(nozzleId).orElseThrow(() -> new ResourceNotFoundException("FuelNozzle", nozzleId));
    }

    private void requireNozzle(long nozzleId) {
        if (!nozzles.existsById(nozzleId)) {
            throw new ResourceNotFoundException("FuelNozzle", nozzleId);
        }
    }

    private String labelOf(FuelNozzle nozzle) {
        String dispenserCode = dispensers.findById(nozzle.dispenserId()).map(Dispenser::code).orElse("?");
        return NozzleMapper.label(dispenserCode, nozzle.nozzleNumber());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private Instant startOf(LocalDate from) {
        return from == null ? null : from.atStartOfDay(clock.getZone()).toInstant();
    }

    private Instant endExclusiveOf(LocalDate to) {
        return to == null ? null : to.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
    }

    private static void requireRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("Query parameter 'from' (" + from + ") must not be after 'to' (" + to + ")");
        }
    }

    private static BusinessRuleException alreadyOpen(String label, Long openId) {
        return new BusinessRuleException("MAINTENANCE_ALREADY_OPEN", "Nozzle " + label + " already has an open maintenance log"
                + (openId == null ? "" : " (" + openId + ")") + "; complete or cancel it first");
    }

    private static BusinessRuleException notOpen(NozzleMaintenanceLog log) {
        return new BusinessRuleException("MAINTENANCE_NOT_OPEN", "Maintenance log " + log.id()
                + " is already " + log.status() + " and can no longer change");
    }

    private static BusinessRuleException timeBeforeStart(String action, Instant when, Instant startedAt) {
        return new BusinessRuleException("INVALID_COMPLETION_TIME", action + " time " + when
                + " must not be before start time " + startedAt);
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("NozzleMaintenanceLog", id);
    }

    /** Resolves nozzle labels once per batch; removed nozzles fall back to {@code #id}. */
    private final class Views {
        private final Map<Long, String> labelByNozzle = new HashMap<>();
        private final Map<Long, String> codeByDispenser = new HashMap<>();

        NozzleMaintenanceResponse toResponse(NozzleMaintenanceLog log) {
            Duration duration = log.duration();
            Long durationMinutes = duration == null ? null : duration.toMinutes();
            return new NozzleMaintenanceResponse(log.id(), log.nozzleId(), label(log.nozzleId()),
                    log.maintenanceType().name(), log.description(), log.status().name(), log.startedAt(),
                    log.completedAt(), log.cancelledAt(), duration, durationMinutes, log.cost(), log.performedBy(),
                    log.notes(), log.startedBy(), log.completedBy(), log.cancelledBy(), log.createdAt(), log.updatedAt());
        }

        NozzleMaintenanceSummaryResponse toSummaryResponse(NozzleMaintenanceSummary summary) {
            return new NozzleMaintenanceSummaryResponse(summary.nozzleId(), label(summary.nozzleId()),
                    summary.completedCount(), summary.inProgressCount(), summary.cancelledCount(),
                    summary.totalDuration(), summary.totalDuration().toMinutes(), summary.totalCost());
        }

        private String label(long nozzleId) {
            return labelByNozzle.computeIfAbsent(nozzleId, id -> nozzles.findById(id)
                    .map(n -> NozzleMapper.label(codeByDispenser.computeIfAbsent(n.dispenserId(),
                            dispId -> dispensers.findById(dispId).map(Dispenser::code).orElse("?")), n.nozzleNumber()))
                    .orElse("#" + id));
        }
    }
}
