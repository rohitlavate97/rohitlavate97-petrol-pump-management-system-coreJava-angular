package com.petrolpump.dto.sale;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Structured sale receipt paired with its printable POS text layout. */
@JsonPropertyOrder({"saleId", "saleNumber", "status", "stationName", "saleTime", "businessDate",
        "shiftName", "attendantName", "customerName", "customerPhone", "vehicleNumber",
        "items", "payments", "totalAmount", "cancellationReason", "text"})
public record SaleReceiptResponse(long saleId, String saleNumber, String status, String stationName,
                                  Instant saleTime, LocalDate businessDate, String shiftName, String attendantName,
                                  String customerName, String customerPhone, String vehicleNumber,
                                  List<SaleResponse.ItemResponse> items, List<SaleResponse.PaymentResponse> payments,
                                  BigDecimal totalAmount, String cancellationReason, String text) {
}
