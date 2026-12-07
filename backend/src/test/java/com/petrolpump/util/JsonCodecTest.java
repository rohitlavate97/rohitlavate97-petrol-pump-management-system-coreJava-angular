package com.petrolpump.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pins the JSON contract the API relies on; runs against the real, configured ObjectMapper. */
class JsonCodecTest {

    enum PaymentMethod { CASH, UPI, CARD }

    record SaleLine(int nozzleId, BigDecimal quantityLitres) {
    }

    record SaleRequest(String customerPhone, PaymentMethod method, BigDecimal pricePerLitre,
                       LocalDate businessDate, OffsetDateTime recordedAt, List<SaleLine> items) {
    }

    private final JsonCodec codec = JsonCodec.defaultCodec();

    private JsonCodecException readFails(String json) {
        return assertThrows(JsonCodecException.class, () -> codec.read(json, SaleRequest.class));
    }

    @Test
    @DisplayName("reads a nested record with enums, decimals, dates and lists")
    void readsRecord() {
        SaleRequest sale = codec.read("""
                {"customerPhone":"9876543210","method":"UPI","pricePerLitre":105.50,
                 "businessDate":"2026-11-16","recordedAt":"2026-11-16T10:00:00+05:30",
                 "items":[{"nozzleId":3,"quantityLitres":12.345}]}""", SaleRequest.class);

        assertEquals(PaymentMethod.UPI, sale.method());
        assertEquals(LocalDate.of(2026, 11, 16), sale.businessDate());
        assertEquals("+05:30", sale.recordedAt().getOffset().toString());
        assertEquals(new SaleLine(3, new BigDecimal("12.345")), sale.items().get(0));
    }

    @Test
    @DisplayName("BigDecimal keeps its exact scale: 105.50 stays 105.50 in and out")
    void exactDecimals() {
        SaleRequest sale = codec.read("{\"pricePerLitre\":105.50}", SaleRequest.class);

        assertEquals(new BigDecimal("105.50"), sale.pricePerLitre());   // equals() compares scale too
        assertEquals("{\"nozzleId\":1,\"quantityLitres\":105.50}",
                codec.writeString(new SaleLine(1, new BigDecimal("105.50"))));
    }

    @Test
    @DisplayName("decimals are written in plain notation, never scientific")
    void plainDecimals() {
        assertEquals("{\"nozzleId\":1,\"quantityLitres\":1000}",
                codec.writeString(new SaleLine(1, new BigDecimal("1E+3"))));
    }

    @Test
    @DisplayName("dates are written as ISO-8601 strings, keeping the offset")
    void isoDates() {
        String json = codec.writeString(new SaleRequest(null, null, null, LocalDate.of(2026, 11, 16),
                OffsetDateTime.parse("2026-11-16T10:00:00+05:30"), List.of()));

        assertTrue(json.contains("\"businessDate\":\"2026-11-16\""), json);
        assertTrue(json.contains("\"recordedAt\":\"2026-11-16T10:00:00+05:30\""), json);
        assertTrue(json.contains("\"customerPhone\":null"), json);
    }

    @Test
    @DisplayName("unknown fields are rejected with their path")
    void unknownField() {
        assertEquals("Unknown field 'pricePerLiter'", readFails("{\"pricePerLiter\":105.5}").getMessage());
        assertEquals("Unknown field 'items[0].colour'",
                readFails("{\"items\":[{\"nozzleId\":1,\"colour\":\"red\"}]}").getMessage());
    }

    @Test
    @DisplayName("wrong types name the offending field")
    void wrongTypes() {
        assertEquals("Invalid value for field 'pricePerLitre'", readFails("{\"pricePerLitre\":\"abc\"}").getMessage());
        assertEquals("Invalid value for field 'method'", readFails("{\"method\":\"CHEQUE\"}").getMessage());
        assertEquals("Invalid value for field 'businessDate'", readFails("{\"businessDate\":\"16/11/2026\"}").getMessage());
        assertEquals("Invalid value for field 'items[0].nozzleId'",
                readFails("{\"items\":[{\"nozzleId\":1.5}]}").getMessage());
        assertEquals("Invalid value for field 'items[0].nozzleId'",
                readFails("{\"items\":[{\"nozzleId\":null}]}").getMessage());
    }

    @Test
    @DisplayName("malformed JSON and trailing content are rejected")
    void malformed() {
        assertEquals("Malformed JSON", readFails("{\"customerPhone\": }").getMessage());
        assertEquals("Malformed JSON", readFails("{'single':'quotes'}").getMessage());
        assertThrows(JsonCodecException.class, () -> codec.read("{} {}", SaleRequest.class));
        assertThrows(JsonCodecException.class, () -> codec.read("[1,2]", SaleRequest.class));
    }

    @Test
    @DisplayName("error messages never expose Java class names")
    void safeMessages() {
        for (String bad : new String[] {"{\"x\":1}", "{\"pricePerLitre\":\"abc\"}", "[]", "{"}) {
            String message = readFails(bad).getMessage();

            assertFalse(message.contains("com.petrolpump"), message);
            assertFalse(message.contains("java."), message);
        }
    }

    @Test
    @DisplayName("the JSON literal null reads as null")
    void nullDocument() {
        assertNull(codec.read("null", SaleRequest.class));
    }

    @Test
    @DisplayName("an object Jackson cannot serialize fails with JsonCodecException")
    void unserializable() {
        assertThrows(JsonCodecException.class, () -> codec.writeBytes(new Object()));
    }
}
