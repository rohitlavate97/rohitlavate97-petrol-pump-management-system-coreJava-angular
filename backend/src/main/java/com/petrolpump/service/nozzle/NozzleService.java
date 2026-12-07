package com.petrolpump.service.nozzle;

import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.nozzle.NozzleResponse;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.util.List;

/** Nozzles on dispensers and the tanks they draw from. */
public interface NozzleService {

    /** A dispenser's nozzles by number. @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown dispenser */
    List<NozzleResponse> listForDispenser(long dispenserId);

    /** All filters optional; grouped by dispenser, then number, by default. */
    Page<NozzleResponse> search(Long dispenserId, Long tankId, NozzleStatus status, PageRequest request);

    /** @throws com.petrolpump.exception.ResourceNotFoundException (404) */
    NozzleResponse get(long id);

    /**
     * Fits a nozzle to a dispenser.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException  (404) unknown dispenser
     * @throws com.petrolpump.exception.ValidationException        (422) unknown tank
     * @throws com.petrolpump.exception.BusinessRuleException      (409) DISPENSER_INACTIVE or TANK_INACTIVE
     * @throws com.petrolpump.exception.DuplicateResourceException (409) number taken on the dispenser
     */
    NozzleResponse create(AuthenticatedUser actor, long dispenserId, NozzleRequests.Create request, RequestMetadata metadata);

    /**
     * Renumbers and/or re-plumbs a nozzle.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) NOZZLE_ACTIVE (moving an active nozzle),
     *                                                        READING_OPEN (moving a nozzle mid-shift), TANK_INACTIVE
     */
    NozzleResponse update(AuthenticatedUser actor, long id, NozzleRequests.Update request, RequestMetadata metadata);

    /**
     * Idempotent: setting the current status changes and audits nothing.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) MAINTENANCE_OPEN
     */
    NozzleResponse changeStatus(AuthenticatedUser actor, long id, NozzleStatus status, RequestMetadata metadata);

    /**
     * Soft delete; frees the number on the dispenser.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) READING_OPEN, MAINTENANCE_OPEN
     */
    void delete(AuthenticatedUser actor, long id, RequestMetadata metadata);
}
