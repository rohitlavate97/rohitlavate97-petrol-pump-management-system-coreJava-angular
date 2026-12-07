package com.petrolpump.service.sale.payment;

import com.petrolpump.entity.Payment;
import com.petrolpump.enums.PaymentMethod;

import java.util.Optional;

/** Cash tender: reference optional, no gateway authorization code needed. */
public final class CashPaymentStrategy implements PaymentStrategy {

    @Override
    public PaymentMethod method() {
        return PaymentMethod.CASH;
    }

    @Override
    public Optional<String> validateReference(String referenceNumber) {
        if (referenceNumber != null && !referenceNumber.isBlank()
                && referenceNumber.strip().length() > Payment.MAX_REFERENCE_LENGTH) {
            return Optional.of("must not exceed " + Payment.MAX_REFERENCE_LENGTH + " characters");
        }
        return Optional.empty();
    }

    @Override
    public String formatReceiptLine(Payment payment) {
        String label = payment.referenceNumber() == null
                ? "CASH"
                : "CASH (" + payment.referenceNumber() + ")";
        return String.format("%-26s Rs %12s", label, payment.amount().toPlainString());
    }
}
