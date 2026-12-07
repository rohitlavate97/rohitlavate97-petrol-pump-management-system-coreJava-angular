package com.petrolpump.entity;

import com.petrolpump.enums.PaymentMethod;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;

/**
 * One tender applied toward a {@link Sale} (table {@code payments}). Split payments produce
 * multiple rows whose amounts sum cleanly to {@code sale.totalAmount()}.
 */
public record Payment(Long id, int lineNumber, PaymentMethod method, BigDecimal amount,
                      String referenceNumber, Instant paidAt) {

    public static final int MONEY_SCALE = 2;
    public static final int MAX_REFERENCE_LENGTH = 100;

    public Payment {
        if (lineNumber < 1) {
            throw new IllegalArgumentException("lineNumber must be at least 1");
        }
        Objects.requireNonNull(method, "method");
        amount = scaledPositive(amount);
        referenceNumber = cleanReference(referenceNumber);
        if (referenceNumber != null && referenceNumber.length() > MAX_REFERENCE_LENGTH) {
            throw new IllegalArgumentException("referenceNumber must not exceed " + MAX_REFERENCE_LENGTH + " characters");
        }
        if (method.requiresReference() && referenceNumber == null) {
            throw new IllegalArgumentException("referenceNumber is required for " + method + " payments");
        }
        Objects.requireNonNull(paidAt, "paidAt");
    }

    /** Creates an unsaved payment line. */
    public static Payment of(int lineNumber, PaymentMethod method, BigDecimal amount, String referenceNumber, Instant paidAt) {
        return new Payment(null, lineNumber, method, amount, referenceNumber, paidAt);
    }

    private static String cleanReference(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static BigDecimal scaledPositive(BigDecimal value) {
        Objects.requireNonNull(value, "amount");
        if (value.signum() <= 0) {
            throw new IllegalArgumentException("payment amount must be greater than 0");
        }
        try {
            return value.setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("payment amount must have at most " + MONEY_SCALE + " decimal places", e);
        }
    }
}
