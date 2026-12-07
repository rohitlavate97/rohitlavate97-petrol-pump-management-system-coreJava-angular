package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SaleEnumsTest {

    @Test
    @DisplayName("SaleStatus and PaymentMethod match V15 CHECK constraints")
    void matchesMigration() throws Exception {
        assertEquals(MigrationSql.names(SaleStatus.class),
                MigrationSql.lastCheckValues("sales_status_check", "status"));
        assertEquals(MigrationSql.names(PaymentMethod.class),
                MigrationSql.lastCheckValues("payments_method_check", "method"));
    }

    @Test
    @DisplayName("status cancellability and payment-method reference rules hold")
    void behavior() {
        assertTrue(SaleStatus.COMPLETED.canCancel());
        assertFalse(SaleStatus.CANCELLED.canCancel());

        assertFalse(PaymentMethod.CASH.requiresReference());
        assertTrue(PaymentMethod.UPI.requiresReference());
        assertTrue(PaymentMethod.CARD.requiresReference());
    }
}
