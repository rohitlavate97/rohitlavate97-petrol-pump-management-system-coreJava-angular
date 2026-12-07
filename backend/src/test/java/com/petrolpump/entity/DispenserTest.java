package com.petrolpump.entity;

import com.petrolpump.enums.DispenserStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispenserTest {

    @Test
    @DisplayName("code and serial number are trimmed and upper-cased; name and make trimmed; blanks become null")
    void normalization() {
        Dispenser dispenser = new Dispenser(" d1 ", "  Front island ", "  ", " tk-2024-001 ", LocalDate.of(2024, 5, 1));

        assertEquals("D1", dispenser.code());
        assertEquals("Front island", dispenser.name());
        assertNull(dispenser.make());
        assertEquals("TK-2024-001", dispenser.serialNumber());
        assertEquals(LocalDate.of(2024, 5, 1), dispenser.installedOn());
        assertNull(Dispenser.normalizeSerialNumber("   "));
    }

    @Test
    @DisplayName("new dispensers are active and can dispense; the status decides, not its name")
    void status() {
        Dispenser dispenser = new Dispenser("D1", "Front", null, null, null);
        assertEquals(DispenserStatus.ACTIVE, dispenser.status());
        assertTrue(dispenser.canDispense());

        dispenser.changeStatus(DispenserStatus.MAINTENANCE);
        assertFalse(dispenser.canDispense());
        assertThrows(NullPointerException.class, () -> dispenser.changeStatus(null));
    }

    @Test
    @DisplayName("a blank code or name is refused")
    void required() {
        assertThrows(IllegalArgumentException.class, () -> new Dispenser(" ", "Front", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new Dispenser("D1", null, null, null, null));
        Dispenser dispenser = new Dispenser("D1", "Front", null, null, null);
        assertThrows(IllegalArgumentException.class, () -> dispenser.changeDetails("D1", "  ", null, null, null));
        assertEquals("Front", dispenser.name(), "a refused change leaves the dispenser as it was");
    }

    @Test
    @DisplayName("the copy constructor copies every field (the fakes hand out copies)")
    void copy() {
        Dispenser original = new Dispenser("D1", "Front", "Gilbarco", "SN-1", LocalDate.of(2023, 1, 2));
        original.changeStatus(DispenserStatus.INACTIVE);

        Dispenser copy = new Dispenser(original);

        assertEquals(original.code(), copy.code());
        assertEquals(original.name(), copy.name());
        assertEquals(original.make(), copy.make());
        assertEquals(original.serialNumber(), copy.serialNumber());
        assertEquals(original.installedOn(), copy.installedOn());
        assertEquals(DispenserStatus.INACTIVE, copy.status());
    }
}
