package com.petrolpump.repository.nozzle;

import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.InMemoryRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongPredicate;

/** Test fake with the schema's unique index on (dispenser, number) among live nozzles. */
public class InMemoryFuelNozzleRepository extends InMemoryRepository<FuelNozzle> implements FuelNozzleRepository {

    private LongPredicate openReading = id -> false;
    private LongPredicate openMaintenance = id -> false;

    public InMemoryFuelNozzleRepository(Clock clock) {
        super("FuelNozzle", FuelNozzle::new, Map.of(
                "dispenserId", Comparator.comparingLong(FuelNozzle::dispenserId),
                "nozzleNumber", Comparator.comparingInt(FuelNozzle::nozzleNumber),
                "createdAt", InMemoryRepository.by(FuelNozzle::createdAt)), clock);
    }

    @Override
    public FuelNozzle save(FuelNozzle nozzle) {
        // A private check, so tests overriding existsByNumber still meet the "index".
        if (numberTaken(nozzle.dispenserId(), nozzle.nozzleNumber(), nozzle.isNew() ? null : nozzle.id())) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE, "fuel_nozzles_number_key",
                    "duplicate key value violates unique constraint \"fuel_nozzles_number_key\"", null);
        }
        return super.save(nozzle);
    }

    private boolean numberTaken(long dispenserId, int number, Long excludingId) {
        return findAll().stream().anyMatch(n -> n.dispenserId() == dispenserId && n.nozzleNumber() == number
                && !n.id().equals(excludingId));
    }

    @Override
    public Optional<FuelNozzle> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public List<FuelNozzle> findByDispenser(long dispenserId) {
        return findAll().stream().filter(n -> n.dispenserId() == dispenserId)
                .sorted(Comparator.comparingInt(FuelNozzle::nozzleNumber)).toList();
    }

    @Override
    public Page<FuelNozzle> search(Long dispenserId, Long tankId, NozzleStatus status, PageRequest request) {
        return page(n -> (dispenserId == null || n.dispenserId() == dispenserId)
                && (tankId == null || n.tankId() == tankId)
                && (status == null || n.status() == status), request);
    }

    @Override
    public void updateMeterReading(long id, BigDecimal reading) {
        FuelNozzle nozzle = findById(id).orElseThrow(() -> new ResourceNotFoundException("FuelNozzle", id));
        nozzle.correctMeterTo(reading);   // same rule as the schema: never below the opening reading
        super.save(nozzle);
    }

    @Override
    public boolean hasOpenReading(long id) {
        return openReading.test(id);
    }

    /** Stands in for the reading query, e.g. {@code id -> readings.findOpenByNozzle(id).isPresent()}. */
    public InMemoryFuelNozzleRepository openReadingWhen(LongPredicate check) {
        this.openReading = Objects.requireNonNull(check, "check");
        return this;
    }

    @Override
    public boolean hasOpenMaintenance(long id) {
        return openMaintenance.test(id);
    }

    /** Stands in for the maintenance query, e.g. {@code id -> maintenanceLogs.findOpenByNozzle(id).isPresent()}. */
    public InMemoryFuelNozzleRepository openMaintenanceWhen(LongPredicate check) {
        this.openMaintenance = Objects.requireNonNull(check, "check");
        return this;
    }

    @Override
    public boolean existsByNumber(long dispenserId, int nozzleNumber, Long excludingId) {
        return numberTaken(dispenserId, nozzleNumber, excludingId);
    }
}
