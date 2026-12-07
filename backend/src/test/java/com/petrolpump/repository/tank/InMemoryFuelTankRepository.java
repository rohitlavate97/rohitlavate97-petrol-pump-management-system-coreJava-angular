package com.petrolpump.repository.tank;

import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.InMemoryRepository;

import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongPredicate;

/** Test fake with the unique tank number and the stock/capacity CHECK constraints of the schema. */
public class InMemoryFuelTankRepository extends InMemoryRepository<FuelTank> implements FuelTankRepository {

    private LongPredicate inUse = id -> false;

    public InMemoryFuelTankRepository(Clock clock) {
        super("FuelTank", FuelTank::new, Map.of(
                "tankNumber", InMemoryRepository.by(FuelTank::tankNumber),
                "capacityLitres", InMemoryRepository.by(FuelTank::capacityLitres),
                "currentStockLitres", InMemoryRepository.by(FuelTank::currentStockLitres),
                "createdAt", InMemoryRepository.by(FuelTank::createdAt)), clock);
    }

    @Override
    public FuelTank save(FuelTank tank) {
        if (existsByNumber(tank.tankNumber(), tank.isNew() ? null : tank.id())) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE, "fuel_tanks_number_key",
                    "duplicate key value violates unique constraint \"fuel_tanks_number_key\"", null);
        }
        return super.save(tank);
    }

    @Override
    public Optional<FuelTank> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public Page<FuelTank> search(TankStatus status, Long fuelCategoryId, String term, PageRequest request) {
        String needle = term == null || term.isBlank() ? null : term.strip().toUpperCase(Locale.ROOT);
        return page(tank -> (status == null || tank.status() == status)
                && (fuelCategoryId == null || tank.fuelCategoryId() == fuelCategoryId)
                && (needle == null || tank.tankNumber().contains(needle)), request);
    }

    @Override
    public boolean existsByNumber(String tankNumber, Long excludingId) {
        String normalized = FuelTank.normalizeNumber(tankNumber);
        return findAll().stream().anyMatch(t -> t.tankNumber().equals(normalized) && !t.id().equals(excludingId));
    }

    @Override
    public List<FuelTank> findActiveBelowThreshold() {
        return findAll().stream().filter(tank -> tank.status() == TankStatus.ACTIVE && tank.isLowStock()).toList();
    }

    @Override
    public boolean isInUse(long id) {
        return inUse.test(id);
    }

    /** Stands in for the nozzle query, e.g. {@code id -> nozzles.findAll().stream().anyMatch(...)}. */
    public InMemoryFuelTankRepository inUseWhen(LongPredicate check) {
        this.inUse = Objects.requireNonNull(check, "check");
        return this;
    }
}
