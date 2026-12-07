package com.petrolpump.dto.sale;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Detailed view of a recorded fuel sale with its line items and payment tenders. */
@JsonPropertyOrder({"id", "saleNumber", "status", "saleTime", "businessDate", "shiftId", "shiftName",
        "customerId", "customerName", "customerPhone", "customerVehicleNumber", "createdBy",
        "totalAmount", "items", "payments", "cancelledAt", "cancelledBy", "cancellationReason",
        "createdAt", "updatedAt"})
public record SaleResponse(long id, String saleNumber, String status, Instant saleTime, LocalDate businessDate,
                           long shiftId, String shiftName, Long customerId, String customerName,
                           String customerPhone, String customerVehicleNumber, long createdBy,
                           BigDecimal totalAmount, List<ItemResponse> items, List<PaymentResponse> payments,
                           Instant cancelledAt, Long cancelledBy, String cancellationReason,
                           Instant createdAt, Instant updatedAt) {

    @JsonPropertyOrder({"id", "lineNumber", "nozzleId", "nozzleLabel", "tankId", "tankNumber",
            "fuelCategoryId", "fuelCategoryCode", "fuelCategoryName", "quantityLitres", "unitPrice", "lineAmount"})
    public record ItemResponse(Long id, int lineNumber, long nozzleId, String nozzleLabel, long tankId,
                               String tankNumber, long fuelCategoryId, String fuelCategoryCode,
                               String fuelCategoryName, BigDecimal quantityLitres, BigDecimal unitPrice,
                               BigDecimal lineAmount) {
    }

    @JsonPropertyOrder({"id", "lineNumber", "method", "amount", "referenceNumber", "paidAt"})
    public record PaymentResponse(Long id, int lineNumber, String method, BigDecimal amount,
                                  String referenceNumber, Instant paidAt) {
    }
}
