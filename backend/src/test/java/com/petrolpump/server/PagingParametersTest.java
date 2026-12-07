package com.petrolpump.server;

import com.petrolpump.exception.BadRequestException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PagingParametersTest {

    private static final SortFields SALES = SortFields.builder()
            .allow("saleTime", "sale_time")
            .allow("totalAmount", "total_amount")
            .allow("id", "id")
            .defaultSort(Sort.by(Sort.Order.desc("saleTime")))
            .build();

    private static PageRequest parse(String query) {
        return new ServerRequest(new FakeHttpExchange("GET", "/api/v1/sales" + query), 100).pageRequest(SALES);
    }

    private static String rejected(String query) {
        return assertThrows(BadRequestException.class, () -> parse(query)).getMessage();
    }

    @Test
    @DisplayName("defaults: first page, 20 items, the resource's default sort")
    void defaults() {
        assertEquals(new PageRequest(0, 20, Sort.by(Sort.Order.desc("saleTime"))), parse(""));
    }

    @Test
    @DisplayName("parses page, size and repeated sort parameters in order")
    void parsesAll() {
        PageRequest request = parse("?page=2&size=50&sort=totalAmount,DESC&sort=id");

        assertEquals(2, request.page());
        assertEquals(50, request.size());
        assertEquals(Sort.by(Sort.Order.desc("totalAmount"), Sort.Order.asc("id")), request.sort());
    }

    @Test
    @DisplayName("invalid page or size is a 400 naming the parameter")
    void invalidPaging() {
        assertTrue(rejected("?page=-1").contains("'page'"));
        assertTrue(rejected("?size=0").contains("'size'"));
        assertTrue(rejected("?size=101").contains("'size'"));
        assertTrue(rejected("?page=first").contains("'page'"));
    }

    @Test
    @DisplayName("unknown sort fields are a 400 listing the sortable fields")
    void unknownSortField() {
        assertEquals("Cannot sort by 'customer_phone'; sortable fields: [id, saleTime, totalAmount]",
                rejected("?sort=customer_phone"));
    }

    @Test
    @DisplayName("malformed sort values are a 400")
    void malformedSort() {
        assertTrue(rejected("?sort=id,sideways").contains("'asc' or 'desc'"));
        assertTrue(rejected("?sort=id,asc,extra").contains("'sort'"));
        assertTrue(rejected("?sort=id&sort=id,desc").contains("more than once"));
        assertTrue(rejected("?sort=,asc").contains("blank"));
    }

    @Test
    @DisplayName("blank sort parameters are ignored")
    void blankSort() {
        assertEquals(SALES.defaultSort(), parse("?sort=").sort());
    }
}
