package com.petrolpump.repository.nozzle;

import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import com.petrolpump.repository.CrudRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Fuel nozzles; soft-deleted rows are invisible to every method. */
public interface FuelNozzleRepository extends CrudRepository<FuelNozzle, Long> {

    /** Grouped by dispenser, then by nozzle number - the order on the forecourt. */
    SortFields SORT_FIELDS = SortFields.builder()
            .allow("dispenserId", "dispenser_id")
            .allow("nozzleNumber", "nozzle_number")
            .allow("createdAt", "created_at")
            .defaultSort(Sort.by(Sort.Order.asc("dispenserId"), Sort.Order.asc("nozzleNumber")))
            .build();

    /** Reads and row-locks the nozzle until the transaction ends. */
    Optional<FuelNozzle> findByIdForUpdate(long id);

    /** A dispenser's live nozzles by number. */
    List<FuelNozzle> findByDispenser(long dispenserId);

    /** All filters optional. */
    Page<FuelNozzle> search(Long dispenserId, Long tankId, NozzleStatus status, PageRequest request);

    boolean existsByNumber(long dispenserId, int nozzleNumber, Long excludingId);

    /**
     * Stores the totalizer (meter readings, Phase 11C); {@link #save} never writes it. Call with the
     * nozzle row locked. The schema refuses a value below the opening reading.
     */
    void updateMeterReading(long id, BigDecimal reading);

    /** Whether a shift's meter reading is open on the nozzle (Phase 11C); it then stays where it is. */
    boolean hasOpenReading(long id);

    /** Whether an {@code IN_PROGRESS} maintenance log holds the nozzle out of service (Phase 11D). */
    boolean hasOpenMaintenance(long id);
}
