package com.petrolpump.service.sale.payment;

import com.petrolpump.entity.Payment;
import com.petrolpump.enums.PaymentMethod;

import java.util.Optional;

/**
 * Polymorphic payment tender rules and receipt line formatting per {@link PaymentMethod}.
 */
public interface PaymentStrategy {

    int MIN_EXTERNAL_REFERENCE_LENGTH = 4;

    PaymentMethod method();

    /** Returns an explanatory error message if {@code referenceNumber} violates this tender's rules. */
    Optional<String> validateReference(String referenceNumber);

    /** Formats a single payment tender for printed POS receipts. */
    String formatReceiptLine(Payment payment);

    static Optional<String> requireExternalReference(String label, String referenceNumber) {
        if (referenceNumber == null || referenceNumber.isBlank()) {
            return Optional.of("is required for " + label + " payments");
        }
        String trimmed = referenceNumber.strip();
        if (trimmed.length() < MIN_EXTERNAL_REFERENCE_LENGTH || trimmed.length() > Payment.MAX_REFERENCE_LENGTH) {
            return Optional.of("must be between " + MIN_EXTERNAL_REFERENCE_LENGTH
                    + " and " + Payment.MAX_REFERENCE_LENGTH + " characters");
        }
        return Optional.empty();
    }
}
