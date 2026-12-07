package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryParametersTest {

    @Test
    @DisplayName("parses simple and repeated parameters in order")
    void simpleAndRepeated() {
        QueryParameters params = QueryParameters.parse("page=0&size=20&sort=name,asc&sort=code,desc");

        assertEquals(Optional.of("0"), params.first("page"));
        assertEquals(List.of("name,asc", "code,desc"), params.all("sort"));
        assertEquals(List.of("page", "size", "sort"), List.copyOf(params.names()));
    }

    @Test
    @DisplayName("decodes percent-encoding as UTF-8 and plus as space")
    void decodes() {
        QueryParameters params = QueryParameters.parse("q=diesel%20premium&city=Pune+East&symbol=%E2%82%B9");

        assertEquals(Optional.of("diesel premium"), params.first("q"));
        assertEquals(Optional.of("Pune East"), params.first("city"));
        assertEquals(Optional.of("₹"), params.first("symbol"));
    }

    @Test
    @DisplayName("encoded separators stay inside the value")
    void encodedSeparators() {
        QueryParameters params = QueryParameters.parse("note=a%26b%3Dc&x=1");

        assertEquals(Optional.of("a&b=c"), params.first("note"));
        assertEquals(Optional.of("1"), params.first("x"));
    }

    @Test
    @DisplayName("flag without '=' has an empty value; empty pairs and names are ignored")
    void edgeCases() {
        QueryParameters params = QueryParameters.parse("active&&=orphan&a=");

        assertEquals(Optional.of(""), params.first("active"));
        assertEquals(Optional.of(""), params.first("a"));
        assertEquals(2, params.names().size());
    }

    @Test
    @DisplayName("null or empty query gives an empty instance")
    void emptyQuery() {
        assertTrue(QueryParameters.parse(null).isEmpty());
        assertTrue(QueryParameters.parse("").isEmpty());
        assertEquals(List.of(), QueryParameters.empty().all("x"));
        assertFalse(QueryParameters.empty().contains("x"));
    }

    @Test
    @DisplayName("malformed percent-encoding is a 400")
    void malformed() {
        assertThrows(BadRequestException.class, () -> QueryParameters.parse("q=%E2%8"));
        assertThrows(BadRequestException.class, () -> QueryParameters.parse("q=%zz"));
    }

    @Test
    @DisplayName("more than the maximum number of parameters is a 400")
    void tooMany() {
        String query = "p=1&".repeat(QueryParameters.MAX_PARAMETERS + 1);

        assertThrows(BadRequestException.class, () -> QueryParameters.parse(query));
    }

    @Test
    @DisplayName("intValue returns default when absent and rejects non-numbers")
    void intValue() {
        QueryParameters params = QueryParameters.parse("page=3&size=abc&blank=");

        assertEquals(3, params.intValue("page", 0));
        assertEquals(20, params.intValue("missing", 20));
        assertEquals(20, params.intValue("blank", 20));
        assertThrows(BadRequestException.class, () -> params.intValue("size", 20));
    }

    @Test
    @DisplayName("returned lists cannot be modified")
    void immutable() {
        QueryParameters params = QueryParameters.parse("a=1");

        assertThrows(UnsupportedOperationException.class, () -> params.all("a").add("2"));
    }
}
