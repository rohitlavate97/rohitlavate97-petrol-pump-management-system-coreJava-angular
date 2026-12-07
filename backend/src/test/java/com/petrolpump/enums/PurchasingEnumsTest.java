package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchasingEnumsTest {

    @Test
    @DisplayName("SupplierStatus and PurchaseOrderStatus match V13 CHECK constraints")
    void matchesMigration() throws Exception {
        assertEquals(MigrationSql.names(SupplierStatus.class),
                MigrationSql.lastCheckValues("suppliers_status_check", "status"));
        assertEquals(MigrationSql.names(PurchaseOrderStatus.class),
                MigrationSql.lastCheckValues("purchase_orders_status_check", "status"));
    }

    @Test
    @DisplayName("PurchaseOrderStatus transition and editing rules hold")
    void orderRules() {
        assertTrue(PurchaseOrderStatus.DRAFT.isEditable());
        assertTrue(PurchaseOrderStatus.DRAFT.canTransitionViaApiTo(PurchaseOrderStatus.SUBMITTED));
        assertTrue(PurchaseOrderStatus.DRAFT.canTransitionViaApiTo(PurchaseOrderStatus.CANCELLED));
        assertFalse(PurchaseOrderStatus.DRAFT.acceptsDelivery());

        assertFalse(PurchaseOrderStatus.SUBMITTED.isEditable());
        assertTrue(PurchaseOrderStatus.SUBMITTED.canTransitionViaApiTo(PurchaseOrderStatus.CANCELLED));
        assertFalse(PurchaseOrderStatus.SUBMITTED.canTransitionViaApiTo(PurchaseOrderStatus.DRAFT));
        assertTrue(PurchaseOrderStatus.SUBMITTED.acceptsDelivery());

        assertTrue(PurchaseOrderStatus.PARTIALLY_RECEIVED.isOpen());
        assertTrue(PurchaseOrderStatus.PARTIALLY_RECEIVED.acceptsDelivery());
        assertFalse(PurchaseOrderStatus.PARTIALLY_RECEIVED.canTransitionViaApiTo(PurchaseOrderStatus.CANCELLED));

        assertFalse(PurchaseOrderStatus.RECEIVED.isOpen());
        assertFalse(PurchaseOrderStatus.CANCELLED.isOpen());
    }
}
