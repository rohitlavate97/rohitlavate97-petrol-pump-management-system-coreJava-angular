package com.petrolpump.dto.purchasing;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** API response representing a fuel delivery purchase invoice and optional immediate tank movement details. */
@JsonPropertyOrder({"id", "supplierId", "supplierCode", "supplierName", "purchaseOrderId", "poNumber",
        "fuelCategoryId", "fuelCategoryCode", "fuelCategoryName", "tankId", "tankNumber",
        "invoiceNumber", "invoiceDate", "quantityLitres", "unitPrice", "taxRate",
        "taxableAmount", "taxAmount", "totalAmount", "paymentStatus", "paidAmount",
        "paymentReference", "paidAt", "notes", "receivedAt", "receivedBy", "updatedBy",
        "stockMovementId", "tankStockAfterLitres", "createdAt", "updatedAt"})
public record FuelPurchaseResponse(long id, long supplierId, String supplierCode, String supplierName,
                                   Long purchaseOrderId, String poNumber, long fuelCategoryId,
                                   String fuelCategoryCode, String fuelCategoryName, long tankId, String tankNumber,
                                   String invoiceNumber, LocalDate invoiceDate, BigDecimal quantityLitres,
                                   BigDecimal unitPrice, BigDecimal taxRate, BigDecimal taxableAmount,
                                   BigDecimal taxAmount, BigDecimal totalAmount, String paymentStatus,
                                   BigDecimal paidAmount, String paymentReference, Instant paidAt, String notes,
                                   Instant receivedAt, long receivedBy, Long updatedBy, Long stockMovementId,
                                   BigDecimal tankStockAfterLitres, Instant createdAt, Instant updatedAt) {
}
