package com.petrolpump.entity;

import com.petrolpump.enums.SupplierStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SupplierTest {

    @Test
    @DisplayName("normalizes code and GSTIN to upper case, email to lower case, and blanks to null")
    void normalization() {
        Supplier supplier = new Supplier(" iocl ", "  Indian Oil Corp ", " 27aapfu0939f1zv ", "  ",
                " 9876543210 ", " Depot@IOCL.In ", "   ");

        assertEquals("IOCL", supplier.code());
        assertEquals("Indian Oil Corp", supplier.name());
        assertEquals("27AAPFU0939F1ZV", supplier.gstin());
        assertNull(supplier.contactPerson());
        assertEquals("9876543210", supplier.phone());
        assertEquals("depot@iocl.in", supplier.email());
        assertNull(supplier.address());
        assertEquals(SupplierStatus.ACTIVE, supplier.status());
    }

    @Test
    @DisplayName("blank code or name is refused; restorer and copy constructor preserve all fields")
    void invariantsAndRestore() {
        assertThrows(IllegalArgumentException.class, () -> new Supplier(" ", "Name", null, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new Supplier("BPCL", " ", null, null, null, null, null));

        Instant at = Instant.parse("2026-12-07T06:00:00Z");
        Supplier restored = SupplierRestorer.restore(4, "bpcl", "Bharat Petroleum", null, "Amit", "9876543210",
                "amit@bpcl.in", "Mumbai", SupplierStatus.INACTIVE, at, at);
        Supplier copy = new Supplier(restored);

        assertEquals("BPCL", copy.code());
        assertEquals(SupplierStatus.INACTIVE, copy.status());
        assertEquals("Amit", copy.contactPerson());
    }
}
