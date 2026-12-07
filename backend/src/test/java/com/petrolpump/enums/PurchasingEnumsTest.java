package com.petrolpump.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchasingEnumsTest {

    @Test
    @DisplayName("SupplierStatus, PurchaseOrderStatus and PaymentStatus match V13/V14 CHECK constraints")
    void matchesMigration() throws Exception {
        assertEquals(MigrationSql.names(SupplierStatus.class),
                MigrationSql.lastCheckValues("suppliers_status_check", "status"));
        assertEquals(MigrationSql.names(PurchaseOrderStatus.class),
                MigrationSql.lastCheckValues("purchase_orders_status_check", "status"));
        assertEquals(MigrationSql.names(PaymentStatus.class),
                MigrationSql.lastCheckValues("fuel_purchases_payment_status_check", "payment_status"));
    }

    @Test
    @DisplayName("PaymentStatus transitions allow settling unpaid/partial invoices and block reopening PAID ones")
    void paymentTransitions() {
        assertTrue(PaymentStatus.UNPAID.isPayable());
        assertTrue(PaymentStatus.UNPAID.canTransitionTo(PaymentStatus.PARTIALLY_PAID));
        assertTrue(PaymentStatus.UNPAID.canTransitionTo(PaymentStatus.PAID));
        assertTrue(PaymentStatus.PARTIALLY_PAID.canTransitionTo(PaymentStatus.PAID));
        assertTrue(PaymentStatus.PAID.canTransitionTo(PaymentStatus.PAID));
        assertFalse(PaymentStatus.PAID.isPayable());
        assertFalse(PaymentStatus.PAID.canTransitionTo(PaymentStatus.UNPAID));
        assertFalse(PaymentStatus.PAID.canTransitionTo(PaymentStatus.PARTIALLY_PAID));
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
