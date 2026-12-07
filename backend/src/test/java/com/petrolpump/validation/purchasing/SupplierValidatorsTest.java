package com.petrolpump.validation.purchasing;

import com.petrolpump.dto.purchasing.SupplierRequests;
import com.petrolpump.validation.ValidationResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupplierValidatorsTest {

    @Test
    @DisplayName("accepts valid Indian supplier fields and validates GSTIN check digit, mobile and email")
    void validation() {
        assertTrue(SupplierValidators.CREATE.validate(new SupplierRequests.Create(
                "IOCL", "Indian Oil Corp", "27AAPFU0939F1ZV", "Amit Sharma", "9876543210",
                "depot@iocl.in", "Mumbai Terminal")).isValid());
        assertTrue(SupplierValidators.CREATE.validate(new SupplierRequests.Create(
                "BPCL", "Bharat Petroleum", null, null, null, null, null)).isValid());

        ValidationResult bad = SupplierValidators.CREATE.validate(new SupplierRequests.Create(
                "bad", "A", "27AAPFU0939F1Z0", null, "12345", "not-an-email", null));
        assertEquals(5, bad.errors().size());

        assertTrue(SupplierValidators.CHANGE_STATUS.validate(new SupplierRequests.ChangeStatus("INACTIVE")).isValid());
        assertEquals(1, SupplierValidators.CHANGE_STATUS.validate(new SupplierRequests.ChangeStatus("DELETED")).errors().size());
    }
}
