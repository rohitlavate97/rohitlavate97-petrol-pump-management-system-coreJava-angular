package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.LowStockTankResponse;
import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.dto.tank.StockMovementResponse;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;

import java.time.LocalDate;
import java.util.List;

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

    /**
     * A tank's ledger, newest first by default. {@code from} and {@code to} are calendar days in the
     * business time zone, both inclusive; either may be {@code null}.
     *
     * @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown tank
     * @throws com.petrolpump.exception.BadRequestException       (400) {@code from} after {@code to}
     */
    Page<StockMovementResponse> movements(long tankId, LocalDate from, LocalDate to, StockMovementType type, PageRequest request);

    /** @throws com.petrolpump.exception.ResourceNotFoundException (404) unknown tank, or a movement of another tank */
    StockMovementResponse movement(long tankId, long movementId);

    /** Active tanks below their threshold, most urgent first ({@link LowStockRanking}), at most {@code limit}. */
    List<LowStockTankResponse> lowStock(int limit);
}
