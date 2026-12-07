package com.petrolpump.entity;

import com.petrolpump.enums.SupplierStatus;

import java.time.Instant;

/** Rebuilds stored suppliers for row mappers. */
public final class SupplierRestorer {

    private SupplierRestorer() {
        throw new AssertionError("Utility class");
    }

    public static Supplier restore(long id, String code, String name, String gstin, String contactPerson, String phone,
                                   String email, String address, SupplierStatus status, Instant createdAt, Instant updatedAt) {
        Supplier supplier = new Supplier(code, name, gstin, contactPerson, phone, email, address);
        supplier.changeStatus(status);
        supplier.assignId(id);
        supplier.markCreated(createdAt);
        supplier.markUpdated(updatedAt);
        return supplier;
    }
}
