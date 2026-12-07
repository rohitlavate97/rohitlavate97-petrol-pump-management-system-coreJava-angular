package com.petrolpump.service.purchasing;

import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.dto.purchasing.FuelPurchaseResponse;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.time.LocalDate;

/** Receiving fuel deliveries into storage tanks and managing invoice settlement status. */
public interface FuelPurchaseService {

    /**
     * Records a received delivery, increments destination tank stock, appends a {@code PURCHASE}
     * stock ledger movement, and updates any linked purchase order's fulfillment status.
     *
     * @throws com.petrolpump.exception.ValidationException        (422) unknown supplier/PO/fuel/tank
     * @throws com.petrolpump.exception.BusinessRuleException      (409) SUPPLIER_INACTIVE, PO_SUPPLIER_MISMATCH,
     *                                                             ORDER_NOT_RECEIVABLE, PO_FUEL_MISMATCH,
     *                                                             PO_QUANTITY_EXCEEDED, TANK_FUEL_MISMATCH,
     *                                                             FUEL_CATEGORY_INACTIVE, TANK_INACTIVE,
     *                                                             CAPACITY_EXCEEDED, INVALID_PAYMENT_AMOUNT
     * @throws com.petrolpump.exception.DuplicateResourceException (409) duplicate invoiceNumber for supplier
     */
    FuelPurchaseResponse receive(AuthenticatedUser actor, FuelPurchaseRequests.Receive request, RequestMetadata metadata);

    /**
     * Updates the payment status and paid amount on a stored purchase invoice.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown fuel purchase
     * @throws com.petrolpump.exception.BusinessRuleException     (409) INVALID_PAYMENT_TRANSITION, INVALID_PAYMENT_AMOUNT
     */
    FuelPurchaseResponse updatePaymentStatus(AuthenticatedUser actor, long id,
                                             FuelPurchaseRequests.UpdatePaymentStatus request, RequestMetadata metadata);

    FuelPurchaseResponse get(long id);

    /** All filters optional; {@code from}/{@code to} filter {@code invoiceDate}, both inclusive. */
    Page<FuelPurchaseResponse> search(Long supplierId, Long purchaseOrderId, Long fuelCategoryId, Long tankId,
                                      PaymentStatus paymentStatus, LocalDate from, LocalDate to, String term,
                                      PageRequest request);
}
