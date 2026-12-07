package com.petrolpump.dto.purchasing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Request bodies of the purchase order endpoints. */
public final class PurchaseOrderRequests {

    private PurchaseOrderRequests() {
        throw new AssertionError("Holder class");
    }

    /** One fuel line in a purchase order request; {@code taxRate} defaults to {@code 0.00}. */
    public record Item(Long fuelCategoryId, BigDecimal quantityLitres, BigDecimal unitPrice, BigDecimal taxRate) {
    }

    /**
     * {@code POST /purchase-orders}.
     *
     * @param poNumber             optional; auto-generated when omitted
     * @param orderDate            optional; defaults to today in the business time zone
     * @param expectedDeliveryDate optional; must not precede {@code orderDate}
     * @param submit               when {@code true}, creates directly in {@code SUBMITTED} state; defaults to {@code false} ({@code DRAFT})
     */
    public record Create(String poNumber, Long supplierId, LocalDate orderDate, LocalDate expectedDeliveryDate,
                         String notes, Boolean submit, List<Item> items) {
    }

    /** {@code PUT /purchase-orders/{id}}: replaces details and items of a {@code DRAFT} order. */
    public record Update(Long supplierId, LocalDate orderDate, LocalDate expectedDeliveryDate, String notes,
                         List<Item> items) {
    }

    /** {@code PATCH /purchase-orders/{id}/status}: {@code SUBMITTED} or {@code CANCELLED} (with {@code reason}). */
    public record ChangeStatus(String status, String reason) {
    }
}
