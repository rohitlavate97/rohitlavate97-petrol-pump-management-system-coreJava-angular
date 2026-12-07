package com.petrolpump.repository.reading;

import com.petrolpump.entity.Shift;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Test fake holding the three shifts V11 seeds, with the same ids. */
public final class InMemoryShiftRepository implements ShiftRepository {

    public static final Shift MORNING = new Shift(1, "Morning", LocalTime.of(6, 0), LocalTime.of(14, 0), false, 10);
    public static final Shift EVENING = new Shift(2, "Evening", LocalTime.of(14, 0), LocalTime.of(22, 0), false, 10);
    public static final Shift NIGHT = new Shift(3, "Night", LocalTime.of(22, 0), LocalTime.of(6, 0), true, 10);

    private final List<Shift> shifts = List.of(NIGHT, MORNING, EVENING);

    @Override
    public Optional<Shift> findById(long id) {
        return shifts.stream().filter(shift -> shift.id() == id).findFirst();
    }

    @Override
    public List<Shift> findAll() {
        return shifts.stream().sorted(Comparator.comparing(Shift::startTime).thenComparingLong(Shift::id)).toList();
    }
}
