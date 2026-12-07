package com.petrolpump.service.dispenser;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.dispenser.DispenserResponse;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

/** Dispenser administration. */
public interface DispenserService {

    Page<DispenserResponse> list(DispenserStatus status, String term, PageRequest request);

    /** @throws com.petrolpump.exception.ResourceNotFoundException (404) */
    DispenserResponse get(long id);

    /** @throws com.petrolpump.exception.DuplicateResourceException (409) code or serial number taken */
    DispenserResponse create(AuthenticatedUser actor, DispenserRequests.Create request, RequestMetadata metadata);

    /**
     * Replaces the details (not the status).
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException  (404)
     * @throws com.petrolpump.exception.DuplicateResourceException (409) code or serial number taken
     */
    DispenserResponse update(AuthenticatedUser actor, long id, DispenserRequests.Update request, RequestMetadata metadata);

    /** Idempotent: setting the current status changes and audits nothing. */
    DispenserResponse changeStatus(AuthenticatedUser actor, long id, DispenserStatus status, RequestMetadata metadata);

    /**
     * Soft delete.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404)
     * @throws com.petrolpump.exception.BusinessRuleException     (409) RESOURCE_IN_USE while nozzles are fitted
     */
    void delete(AuthenticatedUser actor, long id, RequestMetadata metadata);
}
