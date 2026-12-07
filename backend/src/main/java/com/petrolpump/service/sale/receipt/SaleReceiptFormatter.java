package com.petrolpump.service.sale.receipt;

import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.entity.Payment;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.service.sale.payment.PaymentStrategies;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Formats 44-column printable POS receipts using {@link StringBuilder} and polymorphic
 * {@link PaymentStrategies}.
 */
public final class SaleReceiptFormatter {

    private static final String DIVIDER = "--------------------------------------------\n";
    private static final DateTimeFormatter RECEIPT_TIME = DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss");

    private final PaymentStrategies strategies;

    public SaleReceiptFormatter(PaymentStrategies strategies) {
        this.strategies = Objects.requireNonNull(strategies, "strategies");
    }

    public String format(String stationName, SaleResponse sale, String attendantName, ZoneId zone) {
        Objects.requireNonNull(stationName, "stationName");
        Objects.requireNonNull(sale, "sale");
        Objects.requireNonNull(zone, "zone");

        StringBuilder sb = new StringBuilder(512);
        sb.append(center(stationName)).append('\n');
        sb.append(center("FUEL SALES RECEIPT")).append('\n');
        sb.append(DIVIDER);

        if (SaleStatus.CANCELLED.name().equals(sale.status())) {
            sb.append(center("*** CANCELLED RECEIPT ***")).append('\n');
            sb.append(DIVIDER);
        }

        sb.append("Receipt : ").append(sale.saleNumber()).append('\n');
        sb.append("Date    : ").append(RECEIPT_TIME.format(sale.saleTime().atZone(zone))).append('\n');
        sb.append("Shift   : ").append(sale.shiftName() == null ? "-" : sale.shiftName())
                .append(" (").append(sale.businessDate()).append(")\n");
        sb.append("Staff   : ").append(attendantName == null || attendantName.isBlank()
                ? "User #" + sale.createdBy() : attendantName).append('\n');

        if (sale.customerName() != null || sale.customerPhone() != null || sale.customerVehicleNumber() != null) {
            sb.append(DIVIDER);
            if (sale.customerName() != null) {
                sb.append("Customer: ").append(sale.customerName()).append('\n');
            }
            if (sale.customerPhone() != null) {
                sb.append("Phone   : ").append(sale.customerPhone()).append('\n');
            }
            if (sale.customerVehicleNumber() != null) {
                sb.append("Vehicle : ").append(sale.customerVehicleNumber()).append('\n');
            }
        }

        sb.append(DIVIDER);
        sb.append(String.format("%-12s %8s %7s %13s%n", "Fuel/Nozzle", "Litres", "Rate", "Amount"));
        sb.append(DIVIDER);
        for (SaleResponse.ItemResponse item : sale.items()) {
            String desc = (item.fuelCategoryCode() == null ? "FUEL" : item.fuelCategoryCode())
                    + " " + item.nozzleLabel();
            if (desc.length() > 12) {
                desc = desc.substring(0, 12);
            }
            sb.append(String.format("%-12s %8s %7s %13s%n",
                    desc,
                    item.quantityLitres().toPlainString(),
                    item.unitPrice().toPlainString(),
                    item.lineAmount().toPlainString()));
        }

        sb.append(DIVIDER);
        sb.append(String.format("%-26s Rs %12s%n", "TOTAL PAYABLE", sale.totalAmount().toPlainString()));
        sb.append(DIVIDER);
        sb.append("Payments:\n");
        for (SaleResponse.PaymentResponse p : sale.payments()) {
            Payment payment = new Payment(p.id(), p.lineNumber(), PaymentMethod.valueOf(p.method()),
                    p.amount(), p.referenceNumber(), p.paidAt());
            sb.append(strategies.forMethod(payment.method()).formatReceiptLine(payment)).append('\n');
        }

        if (SaleStatus.CANCELLED.name().equals(sale.status())) {
            sb.append(DIVIDER);
            sb.append("Status  : CANCELLED\n");
            if (sale.cancellationReason() != null) {
                sb.append("Reason  : ").append(sale.cancellationReason()).append('\n');
            }
        }

        sb.append(DIVIDER);
        sb.append(center("Thank you! Drive safely.")).append('\n');
        return sb.toString();
    }

    private static String center(String text) {
        int width = 44;
        if (text.length() >= width) {
            return text;
        }
        int pad = (width - text.length()) / 2;
        return " ".repeat(pad) + text;
    }
}
