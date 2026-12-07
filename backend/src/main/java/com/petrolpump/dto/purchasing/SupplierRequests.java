package com.petrolpump.dto.purchasing;

/** Request bodies of the supplier endpoints. */
public final class SupplierRequests {

    private SupplierRequests() {
        throw new AssertionError("Holder class");
    }

    /** {@code POST /suppliers}. */
    public record Create(String code, String name, String gstin, String contactPerson, String phone, String email,
                         String address) {
    }

    /** {@code PUT /suppliers/{id}}: replaces every detail except status; omitted optional fields are cleared. */
    public record Update(String code, String name, String gstin, String contactPerson, String phone, String email,
                         String address) {
    }

    /** {@code PATCH /suppliers/{id}/status}: {@code ACTIVE} or {@code INACTIVE}. */
    public record ChangeStatus(String status) {
    }
}
