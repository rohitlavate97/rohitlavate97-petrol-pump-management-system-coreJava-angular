package com.petrolpump.service.sale.payment;

import com.petrolpump.entity.Payment;
import com.petrolpump.enums.PaymentMethod;

import java.util.Optional;

/** Card tender: requires a non-blank POS approval / RRN reference and prints it on receipts. */
public final class CardPaymentStrategy implements PaymentStrategy {

    @Override
    public PaymentMethod method() {
        return PaymentMethod.CARD;
    }

    @Override
    public Optional<String> validateReference(String referenceNumber) {
        return PaymentStrategy.requireExternalReference("CARD", referenceNumber);
    }

    @Override
    public String formatReceiptLine(Payment payment) {
        String ref = payment.referenceNumber();
        String label = "CARD (" + (ref.length() > 17 ? ref.substring(0, 17) : ref) + ")";
        return String.format("%-26s Rs %12s", label, payment.amount().toPlainString());
    }
}
