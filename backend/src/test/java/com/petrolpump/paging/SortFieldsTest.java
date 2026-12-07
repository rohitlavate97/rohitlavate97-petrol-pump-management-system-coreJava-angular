package com.petrolpump.paging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SortFieldsTest {

    private final SortFields fields = SortFields.builder()
            .allow("name", "name")
            .allow("pricePerLitre", "price_per_litre")
            .allow("createdAt", "fc.created_at")
            .defaultSort(Sort.by(Sort.Order.asc("name")))
            .build();

    @Test
    @DisplayName("maps API properties to columns")
    void columns() {
        assertEquals("price_per_litre", fields.column("pricePerLitre"));
        assertEquals("fc.created_at", fields.column("createdAt"));
        assertTrue(fields.allows("name"));
        assertFalse(fields.allows("price_per_litre"));   // only API names, never raw columns
    }

    @Test
    @DisplayName("resolve returns the default sort when nothing is requested")
    void defaultSort() {
        assertEquals(Sort.by(Sort.Order.asc("name")), fields.resolve(List.of()));
    }

    @Test
    @DisplayName("resolve rejects unknown properties, naming the allowed ones")
    void unknownProperty() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> fields.resolve(List.of(Sort.Order.asc("name;DROP TABLE sales"))));

        assertEquals("Cannot sort by 'name;DROP TABLE sales'; sortable fields: [createdAt, name, pricePerLitre]",
                e.getMessage());
    }

    @Test
    @DisplayName("resolve caps the number of orders")
    void tooManyOrders() {
        SortFields many = SortFields.builder().allow("a", "a").allow("b", "b").allow("c", "c").allow("d", "d").build();

        assertThrows(IllegalArgumentException.class, () -> many.resolve(List.of(
                Sort.Order.asc("a"), Sort.Order.asc("b"), Sort.Order.asc("c"), Sort.Order.asc("d"))));
    }

    @Test
    @DisplayName("unsafe column names are rejected when the whitelist is built")
    void unsafeColumns() {
        for (String unsafe : new String[] {"name; drop table x", "Name", "price-per-litre", "1col", "a.b.c", ""}) {
            assertThrows(IllegalArgumentException.class, () -> SortFields.builder().allow("x", unsafe), unsafe);
        }
    }

    @Test
    @DisplayName("default sort must use allowed properties; duplicates are rejected")
    void builderChecks() {
        assertThrows(IllegalArgumentException.class,
                () -> SortFields.builder().allow("name", "name").defaultSort(Sort.by(Sort.Order.asc("code"))).build());
        assertThrows(IllegalArgumentException.class, () -> SortFields.builder().allow("name", "name").allow("name", "n"));
    }

    @Test
    @DisplayName("properties are listed alphabetically")
    void properties() {
        assertEquals(Set.of("createdAt", "name", "pricePerLitre"), fields.properties());
        assertEquals("[createdAt, name, pricePerLitre]", fields.properties().toString());
    }
}
