package com.petrolpump.validation.dispenser;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.validation.FieldError;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispenserValidatorsTest {

    /** 3 Dec 2026, 00:30 in India - still 2 Dec in UTC. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-02T19:00:00Z"), ZoneId.of("Asia/Kolkata"));
    private final DispenserValidators validators = new DispenserValidators(CLOCK);

    private List<String> errors(DispenserRequests.Create request) {
        return validators.create().validate(request).errors().stream().map(FieldError::field).toList();
    }

    private static DispenserRequests.Create valid() {
        return new DispenserRequests.Create("D1", "Front island", "Tokheim", "TK/2024.001_A-1", LocalDate.of(2024, 5, 1));
    }

    @Test
    @DisplayName("a complete request and a minimal one are valid")
    void validRequests() {
        assertTrue(errors(valid()).isEmpty());
        assertTrue(errors(new DispenserRequests.Create("D1", "Front", null, null, null)).isEmpty());
    }

    @Test
    @DisplayName("code: required, upper-case letters, digits, '_' or '-', at most 20")
    void code() {
        for (String code : new String[] {null, " ", "d1", "D 1", "-D1", "D".repeat(21), "D1!"}) {
            assertEquals(List.of("code"), errors(new DispenserRequests.Create(code, "Front", null, null, null)), String.valueOf(code));
        }
        assertTrue(errors(new DispenserRequests.Create("ISLAND_2-B", "Front", null, null, null)).isEmpty());
    }

    @Test
    @DisplayName("name required, at most 100; make at most 100; serial number in a safe alphabet, at most 60")
    void texts() {
        assertEquals(List.of("name"), errors(new DispenserRequests.Create("D1", " ", null, null, null)));
        assertEquals(List.of("name"), errors(new DispenserRequests.Create("D1", "x".repeat(101), null, null, null)));
        assertEquals(List.of("make"), errors(new DispenserRequests.Create("D1", "Front", "m".repeat(101), null, null)));
        assertEquals(List.of("serialNumber"), errors(new DispenserRequests.Create("D1", "Front", null, "SN 1", null)));
        assertEquals(List.of("serialNumber"), errors(new DispenserRequests.Create("D1", "Front", null, "S".repeat(61), null)));
        assertEquals(List.of("serialNumber"), errors(new DispenserRequests.Create("D1", "Front", null, "", null)));
    }

    @Test
    @DisplayName("installedOn: today in the business time zone is fine, tomorrow is not, nor before 1950")
    void installedOn() {
        LocalDate todayInIndia = LocalDate.of(2026, 12, 3);
        assertTrue(errors(new DispenserRequests.Create("D1", "Front", null, null, todayInIndia)).isEmpty(),
                "already 3 Dec in Kolkata although UTC is still on 2 Dec");
        assertEquals(List.of("installedOn"), errors(new DispenserRequests.Create("D1", "Front", null, null, todayInIndia.plusDays(1))));
        assertEquals(List.of("installedOn"), errors(new DispenserRequests.Create("D1", "Front", null, null, LocalDate.of(1949, 12, 31))));
    }

    @Test
    @DisplayName("update has the same rules; status must be one of the three names")
    void updateAndStatus() {
        assertEquals(List.of("code", "name"), validators.update().validate(new DispenserRequests.Update("d1", null, null, null, null))
                .errors().stream().map(FieldError::field).toList());
        assertTrue(DispenserValidators.CHANGE_STATUS.validate(new DispenserRequests.ChangeStatus("MAINTENANCE")).errors().isEmpty());
        assertEquals(1, DispenserValidators.CHANGE_STATUS.validate(new DispenserRequests.ChangeStatus("BROKEN")).errors().size());
        assertEquals(1, DispenserValidators.CHANGE_STATUS.validate(new DispenserRequests.ChangeStatus(null)).errors().size());
    }
}
