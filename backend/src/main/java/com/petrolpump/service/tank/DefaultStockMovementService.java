package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.LowStockTankResponse;
import com.petrolpump.dto.tank.StockAdjustmentResponse;
import com.petrolpump.dto.tank.StockMovementRequests;
import com.petrolpump.dto.tank.StockMovementResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.enums.StockAdjustmentDirection;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.mapper.FuelTankMapper;
import com.petrolpump.mapper.StockMovementMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Default {@link StockMovementService}.
 *
 * <p>Every stock change follows one recipe: {@code SELECT ... FOR UPDATE} the tank, check the
 * rule against the locked (current) stock, update the tank, append the ledger row with the new
 * balance - all in one transaction. The row lock makes concurrent changes to the same tank wait
 * for each other, so a read-modify-write can't overwrite another one ("lost update"), and the
 * ledger's {@code balance_after_litres} forms an unbroken chain.
 *
 * <p>Date filters are calendar days in the clock's zone (the business time zone): a day is
 * {@code [start of day, start of next day)}, which also handles days with a DST shift.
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
            // TIMESTAMPTZ keeps microseconds and rounds the rest; truncating first keeps the response
            // equal to the stored row and can't round 23:59:59.9999996 into the next day.
            Instant at = clock.instant().truncatedTo(ChronoUnit.MICROS);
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

    @Override
    public Page<StockMovementResponse> movements(long tankId, LocalDate from, LocalDate to, StockMovementType type,
                                                 PageRequest request) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("Query parameter 'from' (" + from + ") must not be after 'to' (" + to + ")");
        }
        requireTank(tankId);
        ZoneId zone = clock.getZone();
        Instant start = from == null ? null : from.atStartOfDay(zone).toInstant();
        Instant end = to == null ? null : to.plusDays(1).atStartOfDay(zone).toInstant();
        return ledger.search(tankId, start, end, type, request).map(StockMovementMapper::toResponse);
    }

    @Override
    public StockMovementResponse movement(long tankId, long movementId) {
        requireTank(tankId);
        return ledger.findById(tankId, movementId).map(StockMovementMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("StockMovement", movementId));
    }

    @Override
    public List<LowStockTankResponse> lowStock(int limit) {
        List<FuelTank> urgent = LowStockRanking.mostUrgent(tanks.findActiveBelowThreshold(), limit);
        if (urgent.isEmpty()) {
            return List.of();
        }
        Map<Long, FuelCategory> byId = categories.findAll().stream().collect(Collectors.toMap(FuelCategory::id, Function.identity()));
        return urgent.stream().map(tank -> FuelTankMapper.toLowStockResponse(tank, byId.get(tank.fuelCategoryId()))).toList();
    }

    /** The ledger of a deleted tank stays in the database for reports but is no longer served here. */
    private void requireTank(long tankId) {
        if (!tanks.existsById(tankId)) {
            throw new ResourceNotFoundException("FuelTank", tankId);
        }
    }
}
