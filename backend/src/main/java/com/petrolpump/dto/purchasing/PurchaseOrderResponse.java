package com.petrolpump.dto.purchasing;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** A purchase order header with its line items. */
@JsonPropertyOrder({"id", "poNumber", "supplierId", "supplierCode", "supplierName", "orderDate", "expectedDeliveryDate",
        "status", "taxableAmount", "taxAmount", "totalAmount", "notes", "createdBy", "submittedAt", "cancelledAt",
        "cancellationReason", "items", "createdAt", "updatedAt"})
public record PurchaseOrderResponse(long id, String poNumber, long supplierId, String supplierCode, String supplierName,
                                    LocalDate orderDate, LocalDate expectedDeliveryDate, String status,
                                    BigDecimal taxableAmount, BigDecimal taxAmount, BigDecimal totalAmount,
                                    String notes, long createdBy, Instant submittedAt, Instant cancelledAt,
                                    String cancellationReason, List<ItemResponse> items,
                                    Instant createdAt, Instant updatedAt) {

    /** One line item of a purchase order. */
    @JsonPropertyOrder({"id", "lineNumber", "fuelCategoryId", "fuelCategoryCode", "fuelCategoryName",
            "quantityLitres", "unitPrice", "taxRate", "taxableAmount", "taxAmount", "lineTotal"})
    public record ItemResponse(Long id, int lineNumber, long fuelCategoryId, String fuelCategoryCode,
                               String fuelCategoryName, BigDecimal quantityLitres, BigDecimal unitPrice,
                               BigDecimal taxRate, BigDecimal taxableAmount, BigDecimal taxAmount, BigDecimal lineTotal) {
    }
}
