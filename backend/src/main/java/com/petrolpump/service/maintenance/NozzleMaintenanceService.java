package com.petrolpump.service.maintenance;

import com.petrolpump.dto.maintenance.NozzleMaintenanceRequests;
import com.petrolpump.dto.maintenance.NozzleMaintenanceResponse;
import com.petrolpump.dto.maintenance.NozzleMaintenanceSummaryResponse;
import com.petrolpump.enums.MaintenanceStatus;
import com.petrolpump.enums.MaintenanceType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.time.LocalDate;
import java.util.List;

/** Lifecycle, history and cost/duration summaries for nozzle maintenance logs. */
public interface NozzleMaintenanceService {

    /**
     * Opens a maintenance log for a nozzle and puts the nozzle into {@code MAINTENANCE}.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown nozzle
     * @throws com.petrolpump.exception.BusinessRuleException     (409) READING_OPEN, MAINTENANCE_ALREADY_OPEN
     */
    NozzleMaintenanceResponse start(AuthenticatedUser actor, long nozzleId, NozzleMaintenanceRequests.Start request,
                                    RequestMetadata metadata);

    /**
     * Completes an open maintenance log and optionally returns the nozzle to {@code ACTIVE}.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown maintenance log
     * @throws com.petrolpump.exception.BusinessRuleException     (409) MAINTENANCE_NOT_OPEN, INVALID_COMPLETION_TIME
     */
    NozzleMaintenanceResponse complete(AuthenticatedUser actor, long maintenanceId, NozzleMaintenanceRequests.Complete request,
                                       RequestMetadata metadata);

    /**
     * Cancels an open maintenance log and optionally returns the nozzle to {@code ACTIVE}.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown maintenance log
     * @throws com.petrolpump.exception.BusinessRuleException     (409) MAINTENANCE_NOT_OPEN, INVALID_COMPLETION_TIME
     */
    NozzleMaintenanceResponse cancel(AuthenticatedUser actor, long maintenanceId, NozzleMaintenanceRequests.Cancel request,
                                     RequestMetadata metadata);

    NozzleMaintenanceResponse get(long maintenanceId);

    /** Maintenance history for one nozzle; {@code from}/{@code to} are inclusive days in the business time zone. */
    Page<NozzleMaintenanceResponse> forNozzle(long nozzleId, LocalDate from, LocalDate to, MaintenanceType type,
                                              MaintenanceStatus status, PageRequest request);

    /** Maintenance history across nozzles; all filters optional. */
    Page<NozzleMaintenanceResponse> search(Long nozzleId, Long dispenserId, LocalDate from, LocalDate to,
                                           MaintenanceType type, MaintenanceStatus status, PageRequest request);

    /** Total completed duration and cost for one nozzle in {@code [from, to]}. */
    NozzleMaintenanceSummaryResponse summarizeNozzle(long nozzleId, LocalDate from, LocalDate to);

    /** Total completed duration and cost per nozzle across nozzles with matching logs in {@code [from, to]}. */
    List<NozzleMaintenanceSummaryResponse> summarizeAcrossNozzles(Long dispenserId, LocalDate from, LocalDate to);
}
