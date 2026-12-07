package com.petrolpump.service.nozzle;

import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.nozzle.NozzleResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.mapper.NozzleMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.DispenserRepository;
import com.petrolpump.repository.fuel.FuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.FuelNozzleRepository;
import com.petrolpump.repository.tank.FuelTankRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.validation.FieldError;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Default {@link NozzleService}.
 *
 * <p><b>Lock order.</b> Every write that takes more than one row lock takes them in the same order:
 * dispenser, then tank, then nozzle. Two transactions that lock in opposite orders can each hold
 * what the other waits for - a deadlock, which PostgreSQL resolves by aborting one of them. With a
 * single order that cycle can't form. The locks matter because the checks they protect are
 * check-then-act: "the tank is active and not being deleted, so fit the nozzle" must not interleave
 * with "the tank feeds no nozzle, so delete it" (which locks the tank too).
 */
public final class DefaultNozzleService implements NozzleService {

    private final FuelNozzleRepository nozzles;
    private final DispenserRepository dispensers;
    private final FuelTankRepository tanks;
    private final FuelCategoryRepository categories;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;

    public DefaultNozzleService(FuelNozzleRepository nozzles, DispenserRepository dispensers, FuelTankRepository tanks,
                                FuelCategoryRepository categories, TransactionOperations transactions, AuditLogger auditLogger) {
        this.nozzles = Objects.requireNonNull(nozzles, "nozzles");
        this.dispensers = Objects.requireNonNull(dispensers, "dispensers");
        this.tanks = Objects.requireNonNull(tanks, "tanks");
        this.categories = Objects.requireNonNull(categories, "categories");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
    }

    @Override
    public List<NozzleResponse> listForDispenser(long dispenserId) {
        if (!dispensers.existsById(dispenserId)) {
            throw new ResourceNotFoundException("Dispenser", dispenserId);
        }
        Views views = new Views();
        return nozzles.findByDispenser(dispenserId).stream().map(views::toResponse).toList();
    }

    @Override
    public Page<NozzleResponse> search(Long dispenserId, Long tankId, NozzleStatus status, PageRequest request) {
        Views views = new Views();
        return nozzles.search(dispenserId, tankId, status, request).map(views::toResponse);
    }

    @Override
    public NozzleResponse get(long id) {
        return new Views().toResponse(nozzles.findById(id).orElseThrow(() -> notFound(id)));
    }

    @Override
    public NozzleResponse create(AuthenticatedUser actor, long dispenserId, NozzleRequests.Create request, RequestMetadata metadata) {
        int number = request.nozzleNumber();
        return transactions.inTransaction(() -> {
            Dispenser dispenser = dispensers.findByIdForUpdate(dispenserId)                     // lock 1: dispenser
                    .orElseThrow(() -> new ResourceNotFoundException("Dispenser", dispenserId));
            if (!dispenser.status().acceptsNewNozzles()) {
                throw new BusinessRuleException("DISPENSER_INACTIVE", "Dispenser " + dispenser.code()
                        + " is inactive; reactivate it before fitting nozzles");
            }
            FuelTank tank = lockFeedableTank(request.tankId());                                  // lock 2: tank
            requireFreeNumber(dispenser, number, null);
            FuelNozzle nozzle = new FuelNozzle(dispenserId, number, tank.id(), request.openingMeterReading());
            FuelNozzle saved = mapUniqueViolation(dispenser, number, () -> nozzles.save(nozzle));
            auditLogger.record(new AuditEvent("NOZZLE_CREATED", "FuelNozzle", saved.id(), actor.userId(), Map.of(
                    "label", NozzleMapper.label(dispenser.code(), number), "tankNumber", tank.tankNumber(),
                    "openingMeterReading", saved.openingMeterReading()), metadata));
            return NozzleMapper.toResponse(saved, dispenser, tank, fuelOf(tank));
        });
    }

    @Override
    public NozzleResponse update(AuthenticatedUser actor, long id, NozzleRequests.Update request, RequestMetadata metadata) {
        // The dispenser never changes, so it can be read before locking - to lock it first.
        long dispenserId = nozzles.findById(id).orElseThrow(() -> notFound(id)).dispenserId();
        return transactions.inTransaction(() -> {
            Dispenser dispenser = dispensers.findByIdForUpdate(dispenserId)                     // lock 1: dispenser
                    .orElseThrow(() -> notFound(id));
            FuelNozzle current = nozzles.findById(id).orElseThrow(() -> notFound(id));
            boolean moving = request.tankId() != current.tankId();
            FuelTank tank = moving ? lockFeedableTank(request.tankId())                         // lock 2: new tank
                    : tanks.findById(current.tankId()).orElseThrow();
            FuelNozzle nozzle = nozzles.findByIdForUpdate(id).orElseThrow(() -> notFound(id));  // lock 3: nozzle
            if (moving && nozzles.hasOpenReading(id)) {
                throw readingOpen(dispenser, nozzle, "connecting it to another tank");
            }
            if (moving && !nozzle.status().allowsTankChange()) {
                throw new BusinessRuleException("NOZZLE_ACTIVE", "Nozzle " + NozzleMapper.label(dispenser.code(), nozzle.nozzleNumber())
                        + " is selling; set it to MAINTENANCE or INACTIVE before connecting it to another tank");
            }
            Map<String, Object> before = Map.of("nozzleNumber", nozzle.nozzleNumber(), "tankId", nozzle.tankId());
            if (request.nozzleNumber() != nozzle.nozzleNumber()) {
                requireFreeNumber(dispenser, request.nozzleNumber(), id);
                nozzle.renumber(request.nozzleNumber());
            }
            nozzle.connectTo(tank.id());
            FuelNozzle saved = mapUniqueViolation(dispenser, nozzle.nozzleNumber(), () -> nozzles.save(nozzle));
            auditLogger.record(new AuditEvent("NOZZLE_UPDATED", "FuelNozzle", id, actor.userId(), Map.of("before", before,
                    "after", Map.of("nozzleNumber", saved.nozzleNumber(), "tankId", saved.tankId())), metadata));
            return NozzleMapper.toResponse(saved, dispenser, tank, fuelOf(tank));
        });
    }

    @Override
    public NozzleResponse changeStatus(AuthenticatedUser actor, long id, NozzleStatus status, RequestMetadata metadata) {
        Objects.requireNonNull(status, "status");
        FuelNozzle result = transactions.inTransaction(() -> {
            FuelNozzle nozzle = nozzles.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            if (nozzle.status() == status) {
                return nozzle;
            }
            if (nozzles.hasOpenMaintenance(id)) {
                Dispenser dispenser = dispensers.findById(nozzle.dispenserId()).orElseThrow();
                throw maintenanceOpen(dispenser, nozzle, "changing its status");
            }
            NozzleStatus before = nozzle.status();
            nozzle.changeStatus(status);
            FuelNozzle saved = nozzles.save(nozzle);
            auditLogger.record(new AuditEvent("NOZZLE_STATUS_CHANGED", "FuelNozzle", id, actor.userId(),
                    Map.of("before", before.name(), "after", status.name()), metadata));
            return saved;
        });
        return new Views().toResponse(result);
    }

    @Override
    public void delete(AuthenticatedUser actor, long id, RequestMetadata metadata) {
        transactions.runInTransaction(() -> {
            FuelNozzle nozzle = nozzles.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
            if (nozzles.hasOpenReading(id)) {
                Dispenser dispenser = dispensers.findById(nozzle.dispenserId()).orElseThrow();
                throw readingOpen(dispenser, nozzle, "removing it");
            }
            if (nozzles.hasOpenMaintenance(id)) {
                Dispenser dispenser = dispensers.findById(nozzle.dispenserId()).orElseThrow();
                throw maintenanceOpen(dispenser, nozzle, "removing it");
            }
            nozzles.deleteById(id);
            auditLogger.record(new AuditEvent("NOZZLE_DELETED", "FuelNozzle", id, actor.userId(), Map.of(
                    "dispenserId", nozzle.dispenserId(), "nozzleNumber", nozzle.nozzleNumber(), "tankId", nozzle.tankId()), metadata));
        });
    }

    /** Locks the tank; an unknown tank is invalid input (422), an inactive one a conflict with its state (409). */
    private FuelTank lockFeedableTank(long tankId) {
        FuelTank tank = tanks.findByIdForUpdate(tankId)
                .orElseThrow(() -> new ValidationException(List.of(new FieldError("tankId", "does not exist", null))));
        if (!tank.status().canFeedNewNozzles()) {
            throw new BusinessRuleException("TANK_INACTIVE", "Tank " + tank.tankNumber()
                    + " is inactive; a nozzle can't draw from it");
        }
        return tank;
    }

    /** A shift's open reading pins the nozzle: its dispensed fuel must come from one tank, through one nozzle. */
    private static BusinessRuleException readingOpen(Dispenser dispenser, FuelNozzle nozzle, String action) {
        return new BusinessRuleException("READING_OPEN", "Nozzle " + NozzleMapper.label(dispenser.code(), nozzle.nozzleNumber())
                + " has an open meter reading; close it before " + action);
    }

    /** An open maintenance log controls the nozzle's status until it is completed or cancelled. */
    private static BusinessRuleException maintenanceOpen(Dispenser dispenser, FuelNozzle nozzle, String action) {
        return new BusinessRuleException("MAINTENANCE_OPEN", "Nozzle " + NozzleMapper.label(dispenser.code(), nozzle.nozzleNumber())
                + " has an open maintenance log; complete or cancel it before " + action);
    }

    private void requireFreeNumber(Dispenser dispenser, int number, Long excludingId) {
        if (nozzles.existsByNumber(dispenser.id(), number, excludingId)) {
            throw new DuplicateResourceException("FuelNozzle", "nozzleNumber", NozzleMapper.label(dispenser.code(), number));
        }
    }

    private static <T> T mapUniqueViolation(Dispenser dispenser, int number, Supplier<T> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE && "fuel_nozzles_number_key".equals(e.constraint())) {
                throw new DuplicateResourceException("FuelNozzle", "nozzleNumber", NozzleMapper.label(dispenser.code(), number));
            }
            throw e;
        }
    }

    private FuelCategory fuelOf(FuelTank tank) {
        return categories.findById(tank.fuelCategoryId()).orElse(null);
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("FuelNozzle", id);
    }

    /**
     * Resolves dispensers, tanks and fuels for a batch of nozzles, each at most once: a page of 20
     * nozzles on 4 dispensers and 3 tanks costs 1 + 4 + 3 lookups, not 3 x 20.
     */
    private final class Views {
        private final Map<Long, Dispenser> dispenserById = new HashMap<>();
        private final Map<Long, FuelTank> tankById = new HashMap<>();
        private Map<Long, FuelCategory> fuelById;

        NozzleResponse toResponse(FuelNozzle nozzle) {
            // Deleting a dispenser or tank with live nozzles is refused, so both exist.
            Dispenser dispenser = dispenserById.computeIfAbsent(nozzle.dispenserId(), id -> dispensers.findById(id).orElseThrow());
            FuelTank tank = tankById.computeIfAbsent(nozzle.tankId(), id -> tanks.findById(id).orElseThrow());
            if (fuelById == null) {
                fuelById = categories.findAll().stream().collect(Collectors.toMap(FuelCategory::id, Function.identity()));
            }
            return NozzleMapper.toResponse(nozzle, dispenser, tank, fuelById.get(tank.fuelCategoryId()));
        }
    }
}
