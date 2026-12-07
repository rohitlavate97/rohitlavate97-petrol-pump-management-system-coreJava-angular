package com.petrolpump.repository.fuel;

import com.petrolpump.entity.FuelCategory;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.CrudRepository;

import java.util.Optional;

/** Fuel categories; soft-deleted rows are invisible to every method. */
public interface FuelCategoryRepository extends CrudRepository<FuelCategory, Long> {

    /** Reads and row-locks the category until the transaction ends (call inside one). */
    Optional<FuelCategory> findByIdForUpdate(long id);

    /**
     * @param active filter on the active flag, or {@code null} for both
     * @param term   case-insensitive substring of code or name, or {@code null}
     */
    Page<FuelCategory> search(Boolean active, String term, PageRequest request);

    /** Whether another (non-deleted) category uses {@code code}; {@code excludingId} may be null. */
    boolean existsByCode(String code, Long excludingId);

    /** Whether another (non-deleted) category uses {@code name}, ignoring case. */
    boolean existsByName(String name, Long excludingId);

    /**
     * Whether anything still refers to the category, which blocks deletion. Nothing does yet:
     * tanks (Phase 10A) and sales (Phase 13A) add their checks here.
     */
    boolean isInUse(long id);
}
