package com.petrolpump.service.sale.payment;

import com.petrolpump.entity.Payment;
import com.petrolpump.enums.PaymentMethod;

import java.util.Optional;

/** UPI tender: requires a non-blank UTR/transaction reference and labels it on receipts. */
public final class UpiPaymentStrategy implements PaymentStrategy {

    @Override
    public PaymentMethod method() {
        return PaymentMethod.UPI;
    }

    @Override
    public Optional<String> validateReference(String referenceNumber) {
        return PaymentStrategy.requireExternalReference("UPI", referenceNumber);
    }

    @Override
    public String formatReceiptLine(Payment payment) {
        String ref = payment.referenceNumber();
        String label = "UPI (" + (ref.length() > 18 ? ref.substring(0, 18) : ref) + ")";
        return String.format("%-26s Rs %12s", label, payment.amount().toPlainString());
    }
}
