package com.petrolpump.paging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageRequestTest {

    @Test
    @DisplayName("offset is computed in long and never overflows")
    void offset() {
        assertEquals(40L, PageRequest.of(2, 20).offset());
        assertEquals(214_748_364_700L, PageRequest.of(Integer.MAX_VALUE, 100).offset());
        // The int version would wrap around to a negative number:
        assertTrue(Integer.MAX_VALUE * 100 < 0);
    }

    @Test
    @DisplayName("page and size are bounded")
    void bounds() {
        assertThrows(IllegalArgumentException.class, () -> PageRequest.of(-1, 20));
        assertThrows(IllegalArgumentException.class, () -> PageRequest.of(0, 0));
        assertThrows(IllegalArgumentException.class, () -> PageRequest.of(0, PageRequest.MAX_SIZE + 1));
    }

    @Test
    @DisplayName("page totals, hasNext and map")
    void page() {
        PageRequest request = PageRequest.of(1, 2);
        Page<Integer> page = new Page<>(List.of(3, 4), request, 5);

        assertEquals(3, page.totalPages());
        assertTrue(page.hasNext());
        assertFalse(new Page<>(List.of(5), PageRequest.of(2, 2), 5).hasNext());
        assertEquals(List.of("#3", "#4"), page.map(n -> "#" + n).content());
        assertEquals(5L, page.map(n -> "#" + n).totalElements());
    }

    @Test
    @DisplayName("a page cannot hold more items than requested")
    void contentSize() {
        assertThrows(IllegalArgumentException.class, () -> new Page<>(List.of(1, 2, 3), PageRequest.of(0, 2), 3));
    }
}
