package com.petrolpump.repository.maintenance;

import com.petrolpump.entity.NozzleMaintenanceLog;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence for {@link NozzleMaintenanceLog}. */
public interface NozzleMaintenanceRepository {

    /** Newest maintenance start first; id breaks ties. */
    SortFields SORT_FIELDS = SortFields.builder()
            .allow("startedAt", "started_at")
            .allow("completedAt", "completed_at")
            .allow("cost", "cost")
            .allow("createdAt", "created_at")
            .allow("id", "id")
            .defaultSort(Sort.by(Sort.Order.desc("startedAt"), Sort.Order.desc("id")))
            .build();

    NozzleMaintenanceLog save(NozzleMaintenanceLog log);

    Optional<NozzleMaintenanceLog> findById(long id);

    /** Reads and row-locks the log until the transaction ends. */
    Optional<NozzleMaintenanceLog> findByIdForUpdate(long id);

    /** The nozzle's open ({@code IN_PROGRESS}) maintenance log, if any (at most one exists). */
    Optional<NozzleMaintenanceLog> findOpenByNozzle(long nozzleId);

    /**
     * All filters optional.
     *
     * @param from lower bound on {@code startedAt}, inclusive
     * @param to   upper bound on {@code startedAt}, exclusive
     */
    Page<NozzleMaintenanceLog> search(Long nozzleId, Long dispenserId, Instant from, Instant to, MaintenanceType type,
                                      MaintenanceStatus status, PageRequest request);

    /** Aggregate counts, duration and cost for a single nozzle in {@code [from, to)}. */
    NozzleMaintenanceSummary summarizeByNozzle(long nozzleId, Instant from, Instant to);

    /** Per-nozzle aggregates across nozzles with matching logs in {@code [from, to)}. */
    List<NozzleMaintenanceSummary> summarizeAcrossNozzles(Long dispenserId, Instant from, Instant to);
}
