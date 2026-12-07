package com.petrolpump.entity;

import java.time.Instant;

/** Rebuilds stored {@link Customer} rows for JDBC and in-memory row mappers. */
public final class CustomerRestorer {

    private CustomerRestorer() {
        throw new AssertionError("Utility class");
    }

    public static Customer restore(long id, Long userId, String name, String phone, String email,
                                   String vehicleNumber, Instant createdAt, Instant updatedAt) {
        Customer customer = new Customer(userId, name, phone, email, vehicleNumber);
        customer.assignId(id);
        customer.markCreated(createdAt);
        customer.markUpdated(updatedAt);
        return customer;
    }
}
