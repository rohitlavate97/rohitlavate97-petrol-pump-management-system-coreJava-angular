package com.petrolpump.dto;

import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageResponseTest {

    @Test
    @DisplayName("computes total pages with ceiling division")
    void totalPages() {
        assertEquals(7, PageResponse.of(List.of(), 0, 20, 134, List.of()).totalPages());
        assertEquals(5, PageResponse.of(List.of(), 0, 20, 100, List.of()).totalPages());
        assertEquals(0, PageResponse.of(List.of(), 0, 20, 0, List.of()).totalPages());
        assertEquals(1, PageResponse.of(List.of(), 0, 20, 1, List.of()).totalPages());
    }

    @Test
    @DisplayName("hasNext is false on the last page")
    void hasNext() {
        assertTrue(PageResponse.of(List.of(), 0, 20, 21, List.of()).hasNext());
        assertFalse(PageResponse.of(List.of(), 1, 20, 21, List.of()).hasNext());
    }

    @Test
    @DisplayName("map converts items and keeps paging data")
    void map() {
        PageResponse<Integer> ids = PageResponse.of(List.of(1, 2), 3, 2, 10, List.of("id,asc"));

        PageResponse<String> labels = ids.map(id -> "T" + id);

        assertEquals(List.of("T1", "T2"), labels.items());
        assertEquals(3, labels.page());
        assertEquals(10L, labels.totalItems());
        assertEquals(5, labels.totalPages());
    }

    @Test
    @DisplayName("rejects invalid paging values and copies lists")
    void validation() {
        assertThrows(IllegalArgumentException.class, () -> PageResponse.of(List.of(), -1, 20, 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> PageResponse.of(List.of(), 0, 0, 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> PageResponse.of(List.of(), 0, 20, -1, List.of()));
        assertThrows(UnsupportedOperationException.class,
                () -> PageResponse.of(new java.util.ArrayList<>(List.of(1)), 0, 1, 1, List.of()).items().clear());
    }

    @Test
    @DisplayName("from(Page) carries content, paging data and the sort in API form")
    void fromPage() {
        Page<String> page = new Page<>(List.of("a", "b"),
                new PageRequest(1, 2, Sort.by(Sort.Order.desc("saleTime"))), 5);

        PageResponse<String> response = PageResponse.from(page);

        assertEquals(List.of("a", "b"), response.items());
        assertEquals(1, response.page());
        assertEquals(2, response.size());
        assertEquals(5L, response.totalItems());
        assertEquals(3, response.totalPages());
        assertEquals(List.of("saleTime,desc"), response.sort());
    }
}
