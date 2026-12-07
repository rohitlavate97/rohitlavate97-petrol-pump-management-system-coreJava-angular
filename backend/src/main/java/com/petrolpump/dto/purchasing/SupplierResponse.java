package com.petrolpump.dto.purchasing;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.time.Instant;

/** A fuel supplier. */
@JsonPropertyOrder({"id", "code", "name", "gstin", "contactPerson", "phone", "email", "address", "status",
        "createdAt", "updatedAt"})
public record SupplierResponse(long id, String code, String name, String gstin, String contactPerson, String phone,
                               String email, String address, String status, Instant createdAt, Instant updatedAt) {
}
