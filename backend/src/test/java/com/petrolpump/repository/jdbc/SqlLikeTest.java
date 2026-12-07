package com.petrolpump.repository.jdbc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SqlLikeTest {

    @Test
    @DisplayName("wildcards and the escape character are escaped so input matches literally")
    void escape() {
        assertEquals("a\\_b", SqlLike.escape("a_b"));
        assertEquals("100\\%", SqlLike.escape("100%"));
        assertEquals("c:\\\\x", SqlLike.escape("c:\\x"));
        assertEquals("plain", SqlLike.escape("plain"));
        assertEquals("%a\\_b%", SqlLike.contains("a_b"));
        assertEquals(" ESCAPE '\\'", SqlLike.ESCAPE_CLAUSE);
    }
}
