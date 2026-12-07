package com.petrolpump.repository.dispenser;

import com.petrolpump.entity.Dispenser;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.CrudRepository;

import java.util.Optional;

/** Dispensers; soft-deleted rows are invisible to every method. */
public interface DispenserRepository extends CrudRepository<Dispenser, Long> {

    /** Reads and row-locks the dispenser until the transaction ends (edits, deletes, nozzle changes). */
    Optional<Dispenser> findByIdForUpdate(long id);

    /** All filters optional: status and a case-insensitive substring of the code or name. */
    Page<Dispenser> search(DispenserStatus status, String term, PageRequest request);

    boolean existsByCode(String code, Long excludingId);

    /** {@code false} for a {@code null} serial number: many dispensers may have none on record. */
    boolean existsBySerialNumber(String serialNumber, Long excludingId);

    /** Whether live nozzles are fitted (Phase 11B adds the check); blocks deletion. */
    boolean isInUse(long id);
}
