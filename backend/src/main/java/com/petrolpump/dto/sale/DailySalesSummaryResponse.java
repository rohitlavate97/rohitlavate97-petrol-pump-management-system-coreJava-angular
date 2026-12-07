package com.petrolpump.dto.sale;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Daily completed sales summary grouped by fuel category and payment method. */
@JsonPropertyOrder({"businessDate", "completedCount", "cancelledCount", "totalLitres", "totalAmount",
        "byFuel", "byPaymentMethod"})
public record DailySalesSummaryResponse(LocalDate businessDate, long completedCount, long cancelledCount,
                                        BigDecimal totalLitres, BigDecimal totalAmount,
                                        List<FuelSummary> byFuel, List<PaymentMethodSummary> byPaymentMethod) {

    @JsonPropertyOrder({"fuelCategoryId", "fuelCategoryCode", "fuelCategoryName", "litres", "amount"})
    public record FuelSummary(long fuelCategoryId, String fuelCategoryCode, String fuelCategoryName,
                              BigDecimal litres, BigDecimal amount) {
    }

    @JsonPropertyOrder({"method", "paymentCount", "amount"})
    public record PaymentMethodSummary(String method, long paymentCount, BigDecimal amount) {
    }
}
