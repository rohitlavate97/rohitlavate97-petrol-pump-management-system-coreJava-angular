package com.petrolpump.repository.nozzle;

import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Repository semantics on the fake; the SQL versions run in the PostgreSQL test. */
class FuelNozzleRepositoryTest {

    private final InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(Clock.systemUTC());

    private FuelNozzle save(long dispenserId, int number, long tankId) {
        return nozzles.save(new FuelNozzle(dispenserId, number, tankId, null));
    }

    @Test
    @DisplayName("a number is unique on its dispenser, not across dispensers; deleting frees it")
    void numbers() {
        FuelNozzle first = save(1, 1, 10);
        save(2, 1, 10);

        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class, () -> save(1, 1, 11));
        assertEquals("fuel_nozzles_number_key", e.constraint());
        assertTrue(nozzles.existsByNumber(1, 1, null));
        assertFalse(nozzles.existsByNumber(1, 1, first.id()), "an edit may keep its own number");

        nozzles.deleteById(first.id());
        save(1, 1, 11);
    }

    @Test
    @DisplayName("a dispenser's nozzles come by number; search filters by dispenser, tank and status, grouped by dispenser")
    void queries() {
        save(1, 3, 10);
        save(1, 1, 11);
        FuelNozzle d2n1 = save(2, 1, 10);
        d2n1.changeStatus(NozzleStatus.MAINTENANCE);
        nozzles.save(d2n1);
        PageRequest page = new PageRequest(0, 10, FuelNozzleRepository.SORT_FIELDS.defaultSort());

        assertEquals(List.of(1, 3), nozzles.findByDispenser(1).stream().map(FuelNozzle::nozzleNumber).toList());
        assertEquals(List.of("1/1", "1/3", "2/1"), nozzles.search(null, null, null, page).content().stream()
                .map(n -> n.dispenserId() + "/" + n.nozzleNumber()).toList());
        assertEquals(2, nozzles.search(null, 10L, null, page).totalElements());
        assertEquals(List.of(d2n1.id()), nozzles.search(null, null, NozzleStatus.MAINTENANCE, page).content().stream()
                .map(FuelNozzle::id).toList());
        assertEquals(1, nozzles.search(1L, 10L, NozzleStatus.ACTIVE, page).totalElements());
    }
}
