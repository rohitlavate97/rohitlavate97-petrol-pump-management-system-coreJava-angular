package com.petrolpump.mapper;

import com.petrolpump.dto.purchasing.SupplierResponse;
import com.petrolpump.entity.Supplier;

/** Converts {@link Supplier} entities to API responses. */
public final class SupplierMapper {

    private SupplierMapper() {
        throw new AssertionError("Utility class");
    }

    public static SupplierResponse toResponse(Supplier supplier) {
        return new SupplierResponse(supplier.id(), supplier.code(), supplier.name(), supplier.gstin(),
                supplier.contactPerson(), supplier.phone(), supplier.email(), supplier.address(),
                supplier.status().name(), supplier.createdAt(), supplier.updatedAt());
    }
}
