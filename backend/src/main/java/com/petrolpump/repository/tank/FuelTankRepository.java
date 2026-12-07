package com.petrolpump.repository.tank;

import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.CrudRepository;

import java.util.List;
import java.util.Optional;

/** Fuel tanks; soft-deleted rows are invisible to every method. */
public interface FuelTankRepository extends CrudRepository<FuelTank, Long> {

    /** Reads and row-locks the tank until the transaction ends: every stock change starts here. */
    Optional<FuelTank> findByIdForUpdate(long id);

    /** All filters optional: status, fuel category, case-insensitive tank-number substring. */
    Page<FuelTank> search(TankStatus status, Long fuelCategoryId, String term, PageRequest request);

    boolean existsByNumber(String tankNumber, Long excludingId);

    /** Active tanks whose stock is below their minimum threshold, in no particular order. */
    List<FuelTank> findActiveBelowThreshold();

    /** Whether nozzles still draw from the tank (Phase 11B adds the check); blocks deletion. */
    boolean isInUse(long id);
}
