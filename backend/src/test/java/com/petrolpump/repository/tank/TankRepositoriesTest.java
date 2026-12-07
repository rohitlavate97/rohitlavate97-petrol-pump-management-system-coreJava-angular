package com.petrolpump.repository.tank;

import com.petrolpump.entity.FuelTank;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Repository semantics on the fakes; the SQL versions run in the PostgreSQL test. */
class TankRepositoriesTest {

    private final InMemoryFuelTankRepository tanks = new InMemoryFuelTankRepository(Clock.systemUTC());

    private FuelTank save(String number, long categoryId) {
        return tanks.save(new FuelTank(number, categoryId, new BigDecimal("20000"), new BigDecimal("2000")));
    }

    @Test
    @DisplayName("tank numbers are unique with the database's constraint name; edits may keep their own number")
    void uniqueness() {
        FuelTank t1 = save("T1", 1);

        DataIntegrityViolationException e = assertThrows(DataIntegrityViolationException.class, () -> save("t1", 2));

        assertEquals("fuel_tanks_number_key", e.constraint());
        assertFalse(tanks.existsByNumber("T1", t1.id()));
    }

    @Test
    @DisplayName("search filters by status, fuel category and number")
    void search() {
        save("T1-PET", 1);
        FuelTank diesel = save("T2-DSL", 2);
        diesel.changeStatus(TankStatus.MAINTENANCE);
        tanks.save(diesel);
        PageRequest page = new PageRequest(0, 10, Sort.by(Sort.Order.asc("tankNumber")));

        assertEquals(List.of("T2-DSL"), tanks.search(TankStatus.MAINTENANCE, null, null, page).content().stream().map(FuelTank::tankNumber).toList());
        assertEquals(List.of("T1-PET"), tanks.search(null, 1L, null, page).content().stream().map(FuelTank::tankNumber).toList());
        assertEquals(2L, tanks.search(null, null, "t", page).totalElements());
    }

    @Test
    @DisplayName("the ledger pages a tank's movements newest first")
    void ledger() {
        InMemoryStockLedgerRepository ledger = new InMemoryStockLedgerRepository();
        Instant t0 = Instant.parse("2026-11-30T04:30:00Z");
        ledger.append(1, StockMovementType.OPENING, new BigDecimal("5000.000"), new BigDecimal("5000.000"), "Opening stock", 7L, t0);
        ledger.append(2, StockMovementType.OPENING, new BigDecimal("100.000"), new BigDecimal("100.000"), "Opening stock", 7L, t0);

        var page = ledger.findByTank(1, new PageRequest(0, 10, StockLedgerRepository.SORT_FIELDS.defaultSort()));

        assertEquals(1L, page.totalElements());
        assertTrue(page.content().get(0).balanceAfterLitres().compareTo(new BigDecimal("5000")) == 0);
    }
}
