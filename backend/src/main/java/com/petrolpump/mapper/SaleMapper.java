package com.petrolpump.mapper;

import com.petrolpump.dto.sale.DailySalesSummaryResponse;
import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.entity.Customer;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.Payment;
import com.petrolpump.entity.Sale;
import com.petrolpump.entity.SaleItem;
import com.petrolpump.entity.Shift;
import com.petrolpump.repository.sale.SaleRepository;

import java.util.List;
import java.util.Map;

/** Converts {@link Sale}, {@link SaleItem}, {@link Payment} and daily summary aggregates to API responses. */
public final class SaleMapper {

    private SaleMapper() {
        throw new AssertionError("Utility class");
    }

    public static SaleResponse toResponse(Sale sale,
                                          Map<Long, Shift> shiftsById,
                                          Map<Long, Customer> customersById,
                                          Map<Long, FuelNozzle> nozzlesById,
                                          Map<Long, Dispenser> dispensersById,
                                          Map<Long, FuelTank> tanksById,
                                          Map<Long, FuelCategory> categoriesById) {
        Shift shift = shiftsById.get(sale.shiftId());
        Customer customer = sale.customerId() == null ? null : customersById.get(sale.customerId());

        List<SaleResponse.ItemResponse> items = sale.items().stream()
                .map(item -> toItemResponse(item, nozzlesById.get(item.nozzleId()), dispensersById,
                        tanksById.get(item.tankId()), categoriesById.get(item.fuelCategoryId())))
                .toList();
        List<SaleResponse.PaymentResponse> payments = sale.payments().stream()
                .map(SaleMapper::toPaymentResponse)
                .toList();

        return new SaleResponse(
                sale.id(), sale.saleNumber(), sale.status().name(), sale.saleTime(), sale.businessDate(),
                sale.shiftId(), shift == null ? "#" + sale.shiftId() : shift.name(),
                sale.customerId(),
                customer == null ? null : customer.name(),
                customer == null ? null : customer.phone(),
                customer == null ? null : customer.vehicleNumber(),
                sale.createdBy(), sale.totalAmount(), items, payments,
                sale.cancelledAt(), sale.cancelledBy(), sale.cancellationReason(),
                sale.createdAt(), sale.updatedAt());
    }

    public static DailySalesSummaryResponse toDailySummary(SaleRepository.DailySummary raw,
                                                           Map<Long, FuelCategory> categoriesById) {
        List<DailySalesSummaryResponse.FuelSummary> byFuel = raw.byFuel().stream()
                .map(f -> {
                    FuelCategory category = categoriesById.get(f.fuelCategoryId());
                    return new DailySalesSummaryResponse.FuelSummary(
                            f.fuelCategoryId(),
                            category == null ? "#" + f.fuelCategoryId() : category.code(),
                            category == null ? "Unknown fuel" : category.name(),
                            f.litres(),
                            f.amount());
                })
                .toList();
        List<DailySalesSummaryResponse.PaymentMethodSummary> byMethod = raw.byPaymentMethod().stream()
                .map(p -> new DailySalesSummaryResponse.PaymentMethodSummary(
                        p.method().name(), p.paymentCount(), p.amount()))
                .toList();
        return new DailySalesSummaryResponse(raw.date(), raw.completedCount(), raw.cancelledCount(),
                raw.totalLitres(), raw.totalAmount(), byFuel, byMethod);
    }

    private static SaleResponse.ItemResponse toItemResponse(SaleItem item, FuelNozzle nozzle,
                                                            Map<Long, Dispenser> dispensersById,
                                                            FuelTank tank, FuelCategory category) {
        String nozzleLabel;
        if (nozzle == null) {
            nozzleLabel = "#" + item.nozzleId();
        } else {
            Dispenser dispenser = dispensersById.get(nozzle.dispenserId());
            nozzleLabel = NozzleMapper.label(dispenser == null ? "?" : dispenser.code(), nozzle.nozzleNumber());
        }
        return new SaleResponse.ItemResponse(
                item.id(), item.lineNumber(), item.nozzleId(), nozzleLabel,
                item.tankId(), tank == null ? "#" + item.tankId() : tank.tankNumber(),
                item.fuelCategoryId(),
                category == null ? null : category.code(),
                category == null ? null : category.name(),
                item.quantityLitres(), item.unitPrice(), item.lineAmount());
    }

    private static SaleResponse.PaymentResponse toPaymentResponse(Payment payment) {
        return new SaleResponse.PaymentResponse(payment.id(), payment.lineNumber(), payment.method().name(),
                payment.amount(), payment.referenceNumber(), payment.paidAt());
    }
}
