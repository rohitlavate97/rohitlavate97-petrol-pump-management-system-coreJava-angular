package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.StockAdjustmentDirection;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.mapper.FuelTankMapper;
import com.petrolpump.mapper.StockMovementMapper;
import com.petrolpump.repository.fuel.FuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.tank.FuelTankRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * Default {@link StockMovementService}.
 *
 * <p>Every stock change follows one recipe: {@code SELECT ... FOR UPDATE} the tank, check the
 * rule against the locked (current) stock, update the tank, append the ledger row with the new
 * balance - all in one transaction. The row lock makes concurrent changes to the same tank wait
 * for each other, so a read-modify-write can't overwrite another one ("lost update"), and the
 * ledger's {@code balance_after_litres} forms an unbroken chain.
 */
public final class DefaultStockMovementService implements StockMovementService {

    private final FuelTankRepository tanks;
    private final StockLedgerRepository ledger;
    private final FuelCategoryRepository categories;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultStockMovementService(FuelTankRepository tanks, StockLedgerRepository ledger, FuelCategoryRepository categories,
                                       TransactionOperations transactions, AuditLogger auditLogger, Clock clock) {
        this.tanks = Objects.requireNonNull(tanks, "tanks");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.categories = Objects.requireNonNull(categories, "categories");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public StockAdjustmentResponse adjust(AuthenticatedUser actor, long tankId, StockMovementRequests.Adjust request,
                                          RequestMetadata metadata) {
        StockAdjustmentDirection direction = StockAdjustmentDirection.valueOf(request.direction());
        BigDecimal quantity = FuelTank.litres(request.quantityLitres(), "quantity");
        String reason = request.reason().strip();
        return transactions.inTransaction(() -> {
            FuelTank tank = tanks.findByIdForUpdate(tankId).orElseThrow(() -> new ResourceNotFoundException("FuelTank", tankId));
            if (tank.status() == TankStatus.INACTIVE) {
                throw new BusinessRuleException("TANK_INACTIVE", "Tank " + tank.tankNumber()
                        + " is inactive; reactivate it before adjusting its stock");
            }
            BigDecimal before = tank.currentStockLitres();
            // Checked against the locked row, so the numbers in the message are the real ones.
            if (direction == StockAdjustmentDirection.LOSS && quantity.compareTo(before) > 0) {
                throw new BusinessRuleException("INSUFFICIENT_STOCK", "Tank " + tank.tankNumber() + " holds " + before
                        + " L; a loss of " + quantity + " L would take it below empty");
            }
            BigDecimal space = tank.capacityLitres().subtract(before);
            if (direction == StockAdjustmentDirection.GAIN && quantity.compareTo(space) > 0) {
                throw new BusinessRuleException("CAPACITY_EXCEEDED", "Tank " + tank.tankNumber() + " has " + space
                        + " L of space left; a gain of " + quantity + " L would exceed its capacity of " + tank.capacityLitres() + " L");
            }
            BigDecimal signed = direction.signed(quantity);
            BigDecimal after = tank.applyMovement(signed);
            FuelTank saved = tanks.save(tank);
            StockMovementType type = direction.movementType();
            Instant at = clock.instant();
            long movementId = ledger.append(tankId, type, signed, after, reason, actor.userId(), at);
            auditLogger.record(new AuditEvent("STOCK_ADJUSTED", "FuelTank", tankId, actor.userId(), Map.of(
                    "tankNumber", tank.tankNumber(), "type", type.name(), "quantityLitres", signed,
                    "balanceBeforeLitres", before, "balanceAfterLitres", after, "reason", reason, "movementId", movementId),
                    metadata));
            StockMovement movement = new StockMovement(movementId, tankId, type, signed, after, reason, actor.userId(), at);
            return new StockAdjustmentResponse(StockMovementMapper.toResponse(movement),
                    FuelTankMapper.toResponse(saved, categories.findById(saved.fuelCategoryId()).orElse(null)));
        });
    }
}
