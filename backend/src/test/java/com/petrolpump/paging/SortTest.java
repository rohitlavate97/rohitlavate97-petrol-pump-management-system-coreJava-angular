package com.petrolpump.paging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SortTest {

    @Test
    @DisplayName("directions parse case-insensitively and reject anything else")
    void directions() {
        assertEquals(Sort.Direction.ASC, Sort.Direction.parse("asc"));
        assertEquals(Sort.Direction.DESC, Sort.Direction.parse(" DESC "));
        assertThrows(IllegalArgumentException.class, () -> Sort.Direction.parse("down"));
    }

    @Test
    @DisplayName("renders back to the API form")
    void apiForm() {
        Sort sort = Sort.by(Sort.Order.desc("saleTime"), Sort.Order.asc("id"));

        assertEquals(List.of("saleTime,desc", "id,asc"), sort.toStrings());
    }

    @Test
    @DisplayName("rejects duplicate properties and blank names")
    void invalid() {
        assertThrows(IllegalArgumentException.class, () -> Sort.by(Sort.Order.asc("name"), Sort.Order.desc("name")));
        assertThrows(IllegalArgumentException.class, () -> Sort.Order.asc(" "));
    }

    @Test
    @DisplayName("unsorted is empty")
    void unsorted() {
        assertTrue(Sort.unsorted().isUnsorted());
    }
}
