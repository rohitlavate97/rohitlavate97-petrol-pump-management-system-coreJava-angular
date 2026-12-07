package com.petrolpump.controller;

import com.petrolpump.enums.TankStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.server.FakeHttpExchange;
import com.petrolpump.server.ServerRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class QueryParamsTest {

    private static ServerRequest get(String query) {
        return new ServerRequest(new FakeHttpExchange("GET", "/api/v1/x?" + query), 10);
    }

    @Test
    @DisplayName("typed values parse; absent parameters are null")
    void parses() {
        ServerRequest request = get("status=maintenance&active=TRUE&fuelCategoryId=3&q=t1");

        assertEquals(TankStatus.MAINTENANCE, QueryParams.enumParam(request, "status", TankStatus.class));
        assertEquals(Boolean.TRUE, QueryParams.booleanParam(request, "active"));
        assertEquals(3L, QueryParams.idParam(request, "fuelCategoryId"));
        assertEquals("t1", QueryParams.termParam(request, "q"));
        assertNull(QueryParams.idParam(get("x=1"), "fuelCategoryId"));
    }

    @Test
    @DisplayName("malformed values are 400s naming the parameter")
    void rejects() {
        assertEquals("Query parameter 'status' must be one of [ACTIVE, MAINTENANCE, INACTIVE]",
                assertThrows(BadRequestException.class, () -> QueryParams.enumParam(get("status=broken"), "status", TankStatus.class)).getMessage());
        assertThrows(BadRequestException.class, () -> QueryParams.booleanParam(get("active=yes"), "active"));
        assertThrows(BadRequestException.class, () -> QueryParams.idParam(get("fuelCategoryId=0"), "fuelCategoryId"));
        assertThrows(BadRequestException.class, () -> QueryParams.idParam(get("fuelCategoryId=abc"), "fuelCategoryId"));
        assertThrows(BadRequestException.class, () -> QueryParams.termParam(get("q=" + "x".repeat(101)), "q"));
    }

    @Test
    @DisplayName("required decimals parse exactly; missing or malformed ones are 400")
    void requiredDecimal() {
        assertEquals(new BigDecimal("1500.5"), QueryParams.requiredDecimalParam(get("dipMm=1500.5"), "dipMm"));
        assertEquals("Query parameter 'dipMm' is required",
                assertThrows(BadRequestException.class, () -> QueryParams.requiredDecimalParam(get("x=1"), "dipMm")).getMessage());
        assertThrows(BadRequestException.class, () -> QueryParams.requiredDecimalParam(get("dipMm=12mm"), "dipMm"));
    }
}
