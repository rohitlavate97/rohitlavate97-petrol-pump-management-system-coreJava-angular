package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.dto.purchasing.SupplierResponse;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

/** Registration, maintenance and soft deletion of fuel suppliers. */
public interface SupplierService {

    Page<SupplierResponse> list(SupplierStatus status, String term, PageRequest request);

    SupplierResponse get(long id);

    /** @throws com.petrolpump.exception.DuplicateResourceException (409) duplicate code or GSTIN */
    SupplierResponse create(AuthenticatedUser actor, SupplierRequests.Create request, RequestMetadata metadata);

    /** @throws com.petrolpump.exception.DuplicateResourceException (409) duplicate code or GSTIN */
    SupplierResponse update(AuthenticatedUser actor, long id, SupplierRequests.Update request, RequestMetadata metadata);

    /** Idempotent: setting the current status changes and audits nothing. */
    SupplierResponse changeStatus(AuthenticatedUser actor, long id, SupplierStatus status, RequestMetadata metadata);

    /**
     * Soft delete; frees code and GSTIN for reuse while keeping historical orders intact.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) RESOURCE_IN_USE while open POs reference this supplier
     */
    void delete(AuthenticatedUser actor, long id, RequestMetadata metadata);
}
