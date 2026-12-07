package com.petrolpump.repository.reading;

import com.petrolpump.entity.Shift;

import java.util.List;
import java.util.Optional;

/** Shift definitions (read-only until Phase 15A). */
public interface ShiftRepository {

    Optional<Shift> findById(long id);

    /** By start time: Morning, Evening, Night. */
    List<Shift> findAll();
}
