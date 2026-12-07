package com.petrolpump.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonWriterTest {

    @Test
    @DisplayName("builds an object with typed fields in insertion order")
    void buildsObject() {
        String json = JsonWriter.object()
                .string("name", "Petrol")
                .number("price", 105.5)
                .bool("active", true)
                .raw("data", "{\"a\":1}")
                .string("missing", null)
                .build();

        assertEquals("{\"name\":\"Petrol\",\"price\":105.5,\"active\":true,\"data\":{\"a\":1},\"missing\":null}", json);
    }

    @Test
    @DisplayName("joins JSON values into an array")
    void array() {
        assertEquals("[{\"a\":1},{\"a\":2}]", JsonWriter.array(java.util.List.of("{\"a\":1}", "{\"a\":2}")));
        assertEquals("[]", JsonWriter.array(java.util.List.of()));
    }

    @Test
    @DisplayName("empty object")
    void emptyObject() {
        assertEquals("{}", JsonWriter.object().build());
    }

    @Test
    @DisplayName("escapes quotes, backslashes and control characters")
    void escapes() {
        assertEquals("\"say \\\"hi\\\"\"", JsonWriter.quote("say \"hi\""));
        assertEquals("\"C:\\\\temp\"", JsonWriter.quote("C:\\temp"));
        assertEquals("\"a\\nb\\tc\"", JsonWriter.quote("a\nb\tc"));
        assertEquals("\"\\u0001\"", JsonWriter.quote("\u0001"));
    }

    @Test
    @DisplayName("keeps non-ASCII characters as-is (UTF-8 is written on the wire)")
    void unicode() {
        assertEquals("\"₹105.50\"", JsonWriter.quote("₹105.50"));
    }
}
