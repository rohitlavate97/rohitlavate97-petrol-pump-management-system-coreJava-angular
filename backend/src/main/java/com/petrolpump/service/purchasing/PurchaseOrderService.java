package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.time.LocalDate;

/** Lifecycle, line items and search for fuel purchase orders. */
public interface PurchaseOrderService {

    /**
     * Creates a purchase order (in {@code DRAFT}, or {@code SUBMITTED} when {@code submit=true}).
     *
     * @throws com.petrolpump.exception.ValidationException        (422) unknown supplier/fuel, duplicate fuel line or invalid dates
     * @throws com.petrolpump.exception.BusinessRuleException      (409) SUPPLIER_INACTIVE, FUEL_CATEGORY_INACTIVE
     * @throws com.petrolpump.exception.DuplicateResourceException (409) duplicate poNumber
     */
    PurchaseOrderResponse create(AuthenticatedUser actor, PurchaseOrderRequests.Create request, RequestMetadata metadata);

    /**
     * Replaces details and line items of a {@code DRAFT} purchase order.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown purchase order
     * @throws com.petrolpump.exception.BusinessRuleException     (409) ORDER_NOT_EDITABLE, SUPPLIER_INACTIVE, FUEL_CATEGORY_INACTIVE
     */
    PurchaseOrderResponse update(AuthenticatedUser actor, long id, PurchaseOrderRequests.Update request, RequestMetadata metadata);

    /**
     * Transitions a purchase order to {@code SUBMITTED} or {@code CANCELLED}.
     *
     * @throws com.petrolpump.exception.BusinessRuleException (409) INVALID_STATUS_TRANSITION
     */
    PurchaseOrderResponse changeStatus(AuthenticatedUser actor, long id, PurchaseOrderRequests.ChangeStatus request,
                                       RequestMetadata metadata);

    PurchaseOrderResponse get(long id);

    /** All filters optional; {@code from}/{@code to} filter {@code orderDate}, both inclusive. */
    Page<PurchaseOrderResponse> search(Long supplierId, PurchaseOrderStatus status, LocalDate from, LocalDate to, String term,
                                       PageRequest request);
}
