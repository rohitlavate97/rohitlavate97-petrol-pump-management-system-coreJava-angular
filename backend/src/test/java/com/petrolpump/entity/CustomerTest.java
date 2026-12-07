package com.petrolpump.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CustomerTest {

    @Test
    @DisplayName("normalizes phone, lower-cases email, upper-cases vehicle number and rejects bad formats")
    void normalizationAndInvariants() {
        Customer customer = new Customer(null, "  Rohan Deshmukh ", " 9876543210 ", "ROHAN@Example.IN ", " mh12ab1234 ");

        assertEquals("Rohan Deshmukh", customer.name());
        assertEquals("9876543210", customer.phone());
        assertEquals("rohan@example.in", customer.email());
        assertEquals("MH12AB1234", customer.vehicleNumber());

        customer.updateDetails("Rohan D.", null, "  mh14xy9999 ");
        assertEquals("Rohan D.", customer.name());
        assertEquals("rohan@example.in", customer.email());
        assertEquals("MH14XY9999", customer.vehicleNumber());

        assertThrows(IllegalArgumentException.class, () -> new Customer(null, "   ", "9876543210", null, null));
        assertThrows(IllegalArgumentException.class, () -> new Customer(null, "Rohan", "1234567890", null, null));
    }
}
