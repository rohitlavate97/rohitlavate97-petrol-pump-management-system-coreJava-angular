package com.petrolpump.mapper;

import com.petrolpump.dto.purchasing.FuelPurchaseResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelPurchase;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.Supplier;

import java.math.BigDecimal;

/** Converts {@link FuelPurchase} entities and related lookup records into API responses. */
public final class FuelPurchaseMapper {

    private FuelPurchaseMapper() {
        throw new AssertionError("Utility class");
    }

    public static FuelPurchaseResponse toResponse(FuelPurchase purchase, Supplier supplier, PurchaseOrder order,
                                                  FuelCategory category, FuelTank tank,
                                                  Long stockMovementId, BigDecimal tankStockAfterLitres) {
        String supplierCode = supplier == null ? "#" + purchase.supplierId() : supplier.code();
        String supplierName = supplier == null ? "Unknown supplier" : supplier.name();
        String poNumber = order == null
                ? (purchase.purchaseOrderId() == null ? null : "#" + purchase.purchaseOrderId())
                : order.poNumber();
        String fuelCategoryCode = category == null ? null : category.code();
        String fuelCategoryName = category == null ? null : category.name();
        String tankNumber = tank == null ? "#" + purchase.tankId() : tank.tankNumber();
        return new FuelPurchaseResponse(purchase.id(), purchase.supplierId(), supplierCode, supplierName,
                purchase.purchaseOrderId(), poNumber, purchase.fuelCategoryId(), fuelCategoryCode, fuelCategoryName,
                purchase.tankId(), tankNumber, purchase.invoiceNumber(), purchase.invoiceDate(),
                purchase.quantityLitres(), purchase.unitPrice(), purchase.taxRate(), purchase.taxableAmount(),
                purchase.taxAmount(), purchase.totalAmount(), purchase.paymentStatus().name(),
                purchase.paidAmount(), purchase.paymentReference(), purchase.paidAt(), purchase.notes(),
                purchase.receivedAt(), purchase.receivedBy(), purchase.updatedBy(),
                stockMovementId, tankStockAfterLitres, purchase.createdAt(), purchase.updatedAt());
    }
}
