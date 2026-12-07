package com.petrolpump.repository.reading;

import com.petrolpump.entity.MeterReading;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;

import java.time.LocalDate;
import java.util.Optional;

/** Nozzle meter readings. Never deleted: a wrong value is corrected, and the correction audited. */
public interface MeterReadingRepository {

    /** Newest business day first, then the latest opened; the id breaks the rest. */
    SortFields SORT_FIELDS = SortFields.builder()
            .allow("readingDate", "reading_date")
            .allow("openedAt", "opened_at")
            .allow("id", "id")
            .defaultSort(Sort.by(Sort.Order.desc("readingDate"), Sort.Order.desc("openedAt"), Sort.Order.desc("id")))
            .build();

    /** Inserts a new reading or updates the readings and closing fields of a stored one. */
    MeterReading save(MeterReading reading);

    Optional<MeterReading> findById(long id);

    /** Reads and row-locks the reading until the transaction ends. */
    Optional<MeterReading> findByIdForUpdate(long id);

    /** The nozzle's open reading, if any (there is at most one). */
    Optional<MeterReading> findOpenByNozzle(long nozzleId);

    /** The nozzle's most recently opened reading - the only one a correction may touch. */
    Optional<MeterReading> findLatestByNozzle(long nozzleId);

    boolean existsForShift(long nozzleId, LocalDate readingDate, long shiftId);

    /**
     * All filters optional.
     *
     * @param from first business day, inclusive
     * @param to   last business day, inclusive
     */
    Page<MeterReading> search(Long nozzleId, Long shiftId, LocalDate from, LocalDate to, MeterReadingStatus status,
                              PageRequest request);

    /** Readings whose opening didn't continue from the previous reading (a non-zero opening gap). */
    Page<MeterReading> findWithOpeningGap(LocalDate from, LocalDate to, PageRequest request);

    /**
     * Readings with a non-zero opening gap OR closed readings whose dispensed volume differs from
     * completed POS sales for the same nozzle, business date and shift (Phase 13A).
     */
    default Page<MeterReading> findDiscrepancies(LocalDate from, LocalDate to, PageRequest request) {
        return findWithOpeningGap(from, to, request);
    }
}
