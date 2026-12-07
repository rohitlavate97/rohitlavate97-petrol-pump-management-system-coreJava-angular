package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

/** Stock movements of fuel tanks: manual adjustments, the ledger, low-stock alerts. */
public interface StockMovementService {

    /**
     * Books a gain or loss found by dipping: locks the tank row, changes the stock and appends the
     * ledger row in one transaction, so concurrent adjustments serialize and none is lost.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown tank
     * @throws com.petrolpump.exception.BusinessRuleException     (409) TANK_INACTIVE, INSUFFICIENT_STOCK or
     *                                                            CAPACITY_EXCEEDED
     */
    StockAdjustmentResponse adjust(AuthenticatedUser actor, long tankId, StockMovementRequests.Adjust request,
                                   RequestMetadata metadata);
}
