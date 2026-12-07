package com.petrolpump.repository.dispenser;

import com.petrolpump.entity.Dispenser;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Repository semantics on the fake; the SQL versions run in the PostgreSQL test. */
class DispenserRepositoryTest {

    private final InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(Clock.systemUTC());

    private Dispenser save(String code, String name, String serial, LocalDate installedOn) {
        return dispensers.save(new Dispenser(code, name, "Tokheim", serial, installedOn));
    }

    private static List<String> codes(List<Dispenser> list) {
        return list.stream().map(Dispenser::code).toList();
    }

    @Test
    @DisplayName("codes and serial numbers are unique (ignoring case) with the database's constraint names")
    void uniqueness() {
        Dispenser d1 = save("D1", "Island 1", "TK-100", null);

        DataIntegrityViolationException code = assertThrows(DataIntegrityViolationException.class, () -> save("d1", "Other", null, null));
        DataIntegrityViolationException serial = assertThrows(DataIntegrityViolationException.class, () -> save("D2", "Island 2", "tk-100", null));

        assertEquals("dispensers_code_key", code.constraint());
        assertEquals("dispensers_serial_number_key", serial.constraint());
        assertFalse(dispensers.existsByCode("D1", d1.id()), "an edit may keep its own code");
        assertFalse(dispensers.existsBySerialNumber("TK-100", d1.id()));
    }

    @Test
    @DisplayName("any number of dispensers may have no serial number")
    void missingSerials() {
        save("D1", "Island 1", null, null);
        save("D2", "Island 2", "  ", null);

        assertFalse(dispensers.existsBySerialNumber(null, null));
        assertEquals(2, dispensers.count());
    }

    @Test
    @DisplayName("search filters by status and by a case-insensitive part of the code or name")
    void search() {
        save("D1", "Front island", null, null);
        Dispenser d2 = save("D2", "Rear island", null, null);
        d2.changeStatus(DispenserStatus.MAINTENANCE);
        dispensers.save(d2);
        save("TRUCK-1", "Truck lane", null, null);
        PageRequest page = new PageRequest(0, 10, Sort.by(Sort.Order.asc("code")));

        assertEquals(List.of("D2"), codes(dispensers.search(DispenserStatus.MAINTENANCE, null, page).content()));
        assertEquals(List.of("D1", "D2"), codes(dispensers.search(null, "ISLAND", page).content()));
        assertEquals(List.of("TRUCK-1"), codes(dispensers.search(null, "truck", page).content()));
        assertEquals(List.of("D1"), codes(dispensers.search(DispenserStatus.ACTIVE, "island", page).content()));
    }

    @Test
    @DisplayName("sorting by installation date puts unknown dates last ascending and first descending, like PostgreSQL")
    void installedOnNulls() {
        save("D1", "One", null, LocalDate.of(2024, 5, 1));
        save("D2", "Two", null, null);
        save("D3", "Three", null, LocalDate.of(2020, 1, 15));

        assertEquals(List.of("D3", "D1", "D2"), codes(dispensers.search(null, null,
                new PageRequest(0, 10, Sort.by(Sort.Order.asc("installedOn")))).content()));
        assertEquals(List.of("D2", "D1", "D3"), codes(dispensers.search(null, null,
                new PageRequest(0, 10, Sort.by(Sort.Order.desc("installedOn")))).content()));
    }

    @Test
    @DisplayName("a deleted dispenser frees its code and serial number")
    void softDelete() {
        Dispenser d1 = save("D1", "Island 1", "TK-100", null);

        assertTrue(dispensers.deleteById(d1.id()));
        save("D1", "Replacement", "TK-100", null);

        assertEquals(1, dispensers.count());
    }
}
