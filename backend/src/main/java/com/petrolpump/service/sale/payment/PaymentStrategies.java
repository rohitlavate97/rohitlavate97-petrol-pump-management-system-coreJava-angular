package com.petrolpump.service.sale.payment;

import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.entity.Payment;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.exception.PaymentMismatchException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.validation.FieldError;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Registry of {@link PaymentStrategy} implementations indexed cleanly in an {@link EnumMap}.
 */
public final class PaymentStrategies {

    private final Map<PaymentMethod, PaymentStrategy> strategies;

    public PaymentStrategies(List<PaymentStrategy> implementations) {
        Objects.requireNonNull(implementations, "implementations");
        EnumMap<PaymentMethod, PaymentStrategy> map = new EnumMap<>(PaymentMethod.class);
        for (PaymentStrategy strategy : implementations) {
            Objects.requireNonNull(strategy, "strategy");
            if (map.put(strategy.method(), strategy) != null) {
                throw new IllegalArgumentException("Duplicate strategy for " + strategy.method());
            }
        }
        for (PaymentMethod method : PaymentMethod.values()) {
            if (!map.containsKey(method)) {
                throw new IllegalStateException("Missing PaymentStrategy for " + method);
            }
        }
        this.strategies = Collections.unmodifiableMap(map);
    }

    public static PaymentStrategies defaults() {
        return new PaymentStrategies(List.of(
                new CashPaymentStrategy(),
                new UpiPaymentStrategy(),
                new CardPaymentStrategy()));
    }

    public PaymentStrategy forMethod(PaymentMethod method) {
        Objects.requireNonNull(method, "method");
        return strategies.get(method);
    }

    /**
     * Applies per-method strategy reference validation, builds immutable {@link Payment} lines, and
     * verifies the tenders sum to {@code expectedTotal}.
     *
     * @throws ValidationException      (422) if any strategy rejects a payment's reference
     * @throws PaymentMismatchException (422) if payment amounts do not equal {@code expectedTotal}
     */
    public List<Payment> buildAndVerify(List<SaleRequests.PaymentInput> inputs, BigDecimal expectedTotal, Instant paidAt) {
        List<FieldError> referenceErrors = new ArrayList<>();
        List<Payment> payments = new ArrayList<>(inputs.size());
        BigDecimal paidSum = BigDecimal.ZERO.setScale(Payment.MONEY_SCALE);

        for (int i = 0; i < inputs.size(); i++) {
            SaleRequests.PaymentInput input = inputs.get(i);
            PaymentMethod method = PaymentMethod.valueOf(input.method());
            PaymentStrategy strategy = forMethod(method);
            var refError = strategy.validateReference(input.referenceNumber());
            if (refError.isPresent()) {
                referenceErrors.add(new FieldError("payments[" + i + "].referenceNumber",
                        refError.get(), input.referenceNumber()));
            }
            if (referenceErrors.isEmpty()) {
                Payment payment = Payment.of(i + 1, method, input.amount(), input.referenceNumber(), paidAt);
                payments.add(payment);
                paidSum = paidSum.add(payment.amount());
            }
        }
        if (!referenceErrors.isEmpty()) {
            throw new ValidationException(referenceErrors);
        }
        if (paidSum.compareTo(expectedTotal) != 0) {
            throw new PaymentMismatchException("Payments total (" + paidSum
                    + ") does not match sale totalAmount (" + expectedTotal + ")");
        }
        return List.copyOf(payments);
    }
}
