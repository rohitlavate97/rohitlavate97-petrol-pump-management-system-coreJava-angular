package com.petrolpump.repository.fuel;

import com.petrolpump.entity.FuelCategory;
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
class FuelRepositoriesTest {

    private final InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(Clock.systemUTC());

    private FuelCategory save(String code, String name, String price) {
        return categories.save(new FuelCategory(code, name, null, new BigDecimal(price)));
    }

    @Test
    @DisplayName("code and name are unique (name ignoring case), with the database's constraint names")
    void uniqueness() {
        save("PETROL", "Petrol", "105.50");

        DataIntegrityViolationException code = assertThrows(DataIntegrityViolationException.class, () -> save("petrol", "Other", "1"));
        DataIntegrityViolationException name = assertThrows(DataIntegrityViolationException.class, () -> save("XP", "PETROL", "1"));

        assertEquals("fuel_categories_code_key", code.constraint());
        assertEquals("fuel_categories_name_key", name.constraint());
    }

    @Test
    @DisplayName("existence checks can exclude the category being edited")
    void existsExcluding() {
        FuelCategory petrol = save("PETROL", "Petrol", "105.50");

        assertTrue(categories.existsByCode("petrol", null));
        assertFalse(categories.existsByCode("PETROL", petrol.id()));
        assertFalse(categories.existsByName("petrol", petrol.id()));
    }

    @Test
    @DisplayName("search filters by active flag and a term in code or name")
    void search() {
        save("PETROL", "Petrol", "105.50");
        FuelCategory diesel = save("DIESEL", "Diesel", "92.35");
        save("XP95", "Premium Petrol", "112.00");
        diesel.deactivate();
        categories.save(diesel);
        PageRequest page = new PageRequest(0, 10, Sort.by(Sort.Order.asc("code")));

        assertEquals(List.of("PETROL", "XP95"), categories.search(null, "petrol", page).content().stream().map(FuelCategory::code).toList());
        assertEquals(List.of("DIESEL"), categories.search(false, null, page).content().stream().map(FuelCategory::code).toList());
    }

    @Test
    @DisplayName("price history pages newest first")
    void history() {
        InMemoryFuelPriceHistoryRepository history = new InMemoryFuelPriceHistoryRepository();
        Instant t0 = Instant.parse("2026-11-01T00:00:00Z");
        history.append(1, null, new BigDecimal("100.00"), t0, 7L, "Initial price");
        history.append(1, new BigDecimal("100.00"), new BigDecimal("101.00"), t0.plusSeconds(60), 7L, "OMC revision");
        history.append(2, null, new BigDecimal("90.00"), t0, 7L, "Initial price");

        var page = history.findByCategory(1, new PageRequest(0, 10, FuelPriceHistoryRepository.SORT_FIELDS.defaultSort()));

        assertEquals(2L, page.totalElements());
        assertEquals("OMC revision", page.content().get(0).reason());
        assertTrue(page.content().get(1).isInitialPrice());
    }
}
