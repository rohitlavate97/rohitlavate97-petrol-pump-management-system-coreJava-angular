package com.petrolpump.service.tank;

import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.dto.tank.FuelTankResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.mapper.FuelTankMapper;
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
import com.petrolpump.validation.FieldError;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Default {@link FuelTankService}.
 *
 * <ul>
 *   <li>The opening stock is a ledger movement written with the tank, so the ledger explains every
 *       litre from day one.</li>
 *   <li>Changes that depend on the current stock (capacity, fuel, delete) lock the tank row first.</li>
 *   <li>Input that is invalid on its own → 422; input that conflicts with the current state → 409.</li>
 * </ul>
 */
public final class DefaultFuelTankService implements FuelTankService {

    static final String OPENING_REASON = "Opening stock";

    private final FuelTankRepository tanks;
    private final StockLedgerRepository ledger;
    private final FuelCategoryRepository categories;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultFuelTankService(FuelTankRepository tanks, StockLedgerRepository ledger, FuelCategoryRepository categories,
                                  TransactionOperations transactions, AuditLogger auditLogger, Clock clock) {
        this.tanks = Objects.requireNonNull(tanks, "tanks");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.categories = Objects.requireNonNull(categories, "categories");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Page<FuelTankResponse> list(TankStatus status, Long fuelCategoryId, String term, PageRequest request) {
        // One query for the (small) category table instead of one per tank.
        Map<Long, FuelCategory> byId = categories.findAll().stream().collect(Collectors.toMap(FuelCategory::id, Function.identity()));
        return tanks.search(status, fuelCategoryId, term, request).map(tank -> FuelTankMapper.toResponse(tank, byId.get(tank.fuelCategoryId())));
    }

    @Override
    public FuelTankResponse get(long id) {
        return respond(load(id));
    }

    @Override
    public FuelTankResponse create(AuthenticatedUser actor, FuelTankRequests.Create request, RequestMetadata metadata) {
        requireActiveCategory(request.fuelCategoryId());
        if (request.minThresholdLitres().compareTo(request.capacityLitres()) >= 0) {
            throw invalid("minThresholdLitres", "must be below the capacity");
        }
        FuelTank tank = new FuelTank(request.tankNumber(), request.fuelCategoryId(), request.capacityLitres(),
                request.minThresholdLitres());
        BigDecimal opening = request.openingStockLitres() == null ? BigDecimal.ZERO : request.openingStockLitres();
        if (opening.compareTo(tank.capacityLitres()) > 0) {
            throw invalid("openingStockLitres", "must not exceed the capacity");
        }
        requireUniqueNumber(tank.tankNumber(), null);
        return mapUniqueViolation(tank.tankNumber(), () -> transactions.inTransaction(() -> {
            BigDecimal balance = tank.applyMovement(opening);
            FuelTank saved = tanks.save(tank);
            ledger.append(saved.id(), StockMovementType.OPENING, FuelTank.litres(opening, "opening"), balance, OPENING_REASON,
                    actor.userId(), clock.instant());
            auditLogger.record(new AuditEvent("TANK_CREATED", "FuelTank", saved.id(), actor.userId(), Map.of(
                    "tankNumber", saved.tankNumber(), "capacityLitres", saved.capacityLitres(), "openingStockLitres", balance), metadata));
            return respond(saved);
        }));
    }

    @Override
    public FuelTankResponse update(AuthenticatedUser actor, long id, FuelTankRequests.Update request, RequestMetadata metadata) {
        return transactions.inTransaction(() -> {
            FuelTank tank = tanks.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("FuelTank", id));
            Map<String, Object> before = snapshot(tank);
            if (request.fuelCategoryId() != tank.fuelCategoryId()) {
                requireActiveCategory(request.fuelCategoryId());
                if (tanks.isInUse(id)) {
                    // Its nozzles would start selling the new fuel under the old label.
                    throw new BusinessRuleException("RESOURCE_IN_USE", "Tank " + tank.tankNumber()
                            + " feeds nozzles; move or remove them before changing its fuel");
                }
                if (!tank.isEmpty()) {
                    throw new BusinessRuleException("TANK_NOT_EMPTY", "Only an empty tank can change its fuel; it holds "
                            + tank.currentStockLitres() + " L");
                }
                tank.changeFuelCategory(request.fuelCategoryId());
            }
            BigDecimal capacity = FuelTank.litres(request.capacityLitres(), "capacity");
            if (capacity.compareTo(tank.currentStockLitres()) < 0) {
                throw new BusinessRuleException("CAPACITY_BELOW_STOCK",
                        "Capacity can't be below the current stock of " + tank.currentStockLitres() + " L");
            }
            BigDecimal threshold = FuelTank.litres(request.minThresholdLitres(), "minimum threshold");
            if (threshold.compareTo(capacity) >= 0) {
                throw invalid("minThresholdLitres", "must be below the capacity");
            }
            // Order matters: a new threshold must fit the new capacity, and vice versa.
            if (capacity.compareTo(tank.capacityLitres()) >= 0) {
                tank.changeCapacity(capacity);
                tank.changeThreshold(threshold);
            } else {
                tank.changeThreshold(threshold);
                tank.changeCapacity(capacity);
            }
            tank.changeNumber(request.tankNumber());
            requireUniqueNumber(tank.tankNumber(), id);
            FuelTank saved = mapUniqueViolation(tank.tankNumber(), () -> tanks.save(tank));
            auditLogger.record(new AuditEvent("TANK_UPDATED", "FuelTank", id, actor.userId(),
                    Map.of("before", before, "after", snapshot(saved)), metadata));
            return respond(saved);
        });
    }

    @Override
    public FuelTankResponse changeStatus(AuthenticatedUser actor, long id, TankStatus status, RequestMetadata metadata) {
        return transactions.inTransaction(() -> {
            FuelTank tank = load(id);
            if (tank.status() == status) {
                return respond(tank);
            }
            TankStatus before = tank.status();
            tank.changeStatus(status);
            FuelTank saved = tanks.save(tank);
            auditLogger.record(new AuditEvent("TANK_STATUS_CHANGED", "FuelTank", id, actor.userId(),
                    Map.of("before", before.name(), "after", status.name()), metadata));
            return respond(saved);
        });
    }

    @Override
    public void delete(AuthenticatedUser actor, long id, RequestMetadata metadata) {
        transactions.runInTransaction(() -> {
            FuelTank tank = tanks.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("FuelTank", id));
            if (!tank.isEmpty()) {
                throw new BusinessRuleException("TANK_NOT_EMPTY", "Tank " + tank.tankNumber() + " still holds "
                        + tank.currentStockLitres() + " L; empty it before deleting");
            }
            if (tanks.isInUse(id)) {
                throw new BusinessRuleException("RESOURCE_IN_USE", "Tank " + tank.tankNumber() + " still feeds nozzles");
            }
            tanks.deleteById(id);
            auditLogger.record(new AuditEvent("TANK_DELETED", "FuelTank", id, actor.userId(),
                    Map.of("tankNumber", tank.tankNumber()), metadata));
        });
    }

    private FuelTank load(long id) {
        return tanks.findById(id).orElseThrow(() -> new ResourceNotFoundException("FuelTank", id));
    }

    private FuelTankResponse respond(FuelTank tank) {
        return FuelTankMapper.toResponse(tank, categories.findById(tank.fuelCategoryId()).orElse(null));
    }

    /** A reference in the body that doesn't resolve is a field error (422), not a missing resource (404). */
    private void requireActiveCategory(long fuelCategoryId) {
        FuelCategory category = categories.findById(fuelCategoryId)
                .orElseThrow(() -> invalid("fuelCategoryId", "does not exist"));
        if (!category.isActive()) {
            throw invalid("fuelCategoryId", "refers to an inactive fuel category");
        }
    }

    private void requireUniqueNumber(String tankNumber, Long excludingId) {
        if (tanks.existsByNumber(tankNumber, excludingId)) {
            throw new DuplicateResourceException("FuelTank", "tankNumber", tankNumber);
        }
    }

    private static <T> T mapUniqueViolation(String tankNumber, Supplier<T> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE && "fuel_tanks_number_key".equals(e.constraint())) {
                throw new DuplicateResourceException("FuelTank", "tankNumber", tankNumber);
            }
            throw e;
        }
    }

    private static Map<String, Object> snapshot(FuelTank tank) {
        return Map.of("tankNumber", tank.tankNumber(), "fuelCategoryId", tank.fuelCategoryId(),
                "capacityLitres", tank.capacityLitres(), "minThresholdLitres", tank.minThresholdLitres());
    }

    private static ValidationException invalid(String field, String message) {
        return new ValidationException(List.of(new FieldError(field, message, null)));
    }
}
