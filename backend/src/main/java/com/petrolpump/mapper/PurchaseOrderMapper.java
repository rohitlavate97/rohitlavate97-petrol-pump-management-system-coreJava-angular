package com.petrolpump.mapper;

import com.petrolpump.dto.purchasing.PurchaseOrderResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.PurchaseOrderItem;
import com.petrolpump.entity.Supplier;

import java.util.List;
import java.util.Map;

/** Converts {@link PurchaseOrder} and its items to API responses. */
public final class PurchaseOrderMapper {

    private PurchaseOrderMapper() {
        throw new AssertionError("Utility class");
    }

    public static PurchaseOrderResponse toResponse(PurchaseOrder order, Supplier supplier,
                                                   Map<Long, FuelCategory> categoriesById) {
        String supplierCode = supplier == null ? "#" + order.supplierId() : supplier.code();
        String supplierName = supplier == null ? "Unknown supplier" : supplier.name();
        List<PurchaseOrderResponse.ItemResponse> items = order.items().stream()
                .map(item -> toItemResponse(item, categoriesById.get(item.fuelCategoryId())))
                .toList();
        return new PurchaseOrderResponse(order.id(), order.poNumber(), order.supplierId(), supplierCode, supplierName,
                order.orderDate(), order.expectedDeliveryDate(), order.status().name(), order.taxableAmount(),
                order.taxAmount(), order.totalAmount(), order.notes(), order.createdBy(), order.submittedAt(),
                order.cancelledAt(), order.cancellationReason(), items, order.createdAt(), order.updatedAt());
    }

    private static PurchaseOrderResponse.ItemResponse toItemResponse(PurchaseOrderItem item, FuelCategory category) {
        return new PurchaseOrderResponse.ItemResponse(item.id(), item.lineNumber(), item.fuelCategoryId(),
                category == null ? null : category.code(), category == null ? null : category.name(),
                item.quantityLitres(), item.unitPrice(), item.taxRate(), item.taxableAmount(), item.taxAmount(),
                item.lineTotal());
    }
}
