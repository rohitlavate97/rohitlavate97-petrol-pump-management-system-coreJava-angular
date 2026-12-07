package com.petrolpump.repository.jdbc;

import com.petrolpump.paging.Sort;
import com.petrolpump.paging.SortFields;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PageSqlTest {

    private static final SortFields SALES = SortFields.builder()
            .allow("saleTime", "s.sale_time")
            .allow("totalAmount", "s.total_amount")
            .allow("id", "s.id")
            .tieBreakColumn("s.id")
            .build();

    private static final String SELECT = "SELECT s.* FROM sales s WHERE s.status = ?";

    @Test
    @DisplayName("ORDER BY uses whitelisted columns, explicit nulls ordering and an id tie-break")
    void orderBy() {
        assertEquals(SELECT + " ORDER BY s.sale_time DESC NULLS FIRST, s.total_amount ASC NULLS LAST, s.id ASC LIMIT ? OFFSET ?",
                PageSql.paged(SELECT, Sort.by(Sort.Order.desc("saleTime"), Sort.Order.asc("totalAmount")), SALES));
    }

    @Test
    @DisplayName("no duplicate tie-break when the sort already includes the id column")
    void tieBreakAlreadyPresent() {
        assertEquals(" ORDER BY s.id DESC NULLS FIRST", PageSql.orderBy(Sort.by(Sort.Order.desc("id")), SALES));
    }

    @Test
    @DisplayName("unsorted requests still get a deterministic order")
    void unsorted() {
        assertEquals(" ORDER BY s.id ASC", PageSql.orderBy(Sort.unsorted(), SALES));
        assertEquals(" ORDER BY id ASC", PageSql.orderBy(Sort.unsorted(), SortFields.builder().build()));
    }

    @Test
    @DisplayName("a base SELECT that already orders or limits is rejected")
    void baseSelectChecked() {
        assertThrows(IllegalArgumentException.class,
                () -> PageSql.paged("SELECT * FROM sales ORDER BY id", Sort.unsorted(), SALES));
        assertThrows(IllegalArgumentException.class,
                () -> PageSql.paged("SELECT * FROM sales\nLIMIT 5", Sort.unsorted(), SALES));
    }

    @Test
    @DisplayName("a property outside the whitelist can never reach the SQL")
    void unknownProperty() {
        assertThrows(IllegalArgumentException.class,
                () -> PageSql.orderBy(Sort.by(Sort.Order.asc("s.id; DROP TABLE sales")), SALES));
    }

    @Test
    @DisplayName("unsafe tie-break columns are rejected when the whitelist is built")
    void unsafeTieBreak() {
        assertThrows(IllegalArgumentException.class, () -> SortFields.builder().tieBreakColumn("id; --"));
    }
}
