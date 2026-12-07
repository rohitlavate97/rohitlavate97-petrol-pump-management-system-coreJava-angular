package com.petrolpump.validation.purchasing;

import com.petrolpump.dto.purchasing.FuelPurchaseRequests;
import com.petrolpump.entity.FuelPurchase;
import com.petrolpump.enums.PaymentStatus;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Validation for fuel purchase delivery receipts and payment updates; needs {@link Clock} for {@code invoiceDate}. */
public final class FuelPurchaseValidators {

    public static final LocalDate EARLIEST_INVOICE_DATE = LocalDate.of(2000, 1, 1);
    public static final int MAX_PAYMENT_REFERENCE_LENGTH = 100;
    public static final int MAX_NOTES_LENGTH = 500;
    private static final BigDecimal MAX_MONEY_AMOUNT = new BigDecimal("999999999999.99");

    private static final Set<String> PAYMENT_STATUS_NAMES = Arrays.stream(PaymentStatus.values())
            .map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    private static final Rule<BigDecimal> TAX_RATE = Rules.<BigDecimal>positiveOrZero()
            .and(Rules.maxDecimalPlaces(FuelPurchase.MONEY_SCALE))
            .and(Rules.max(FuelPurchase.MAX_TAX_RATE));

    private static final Rule<BigDecimal> NON_NEGATIVE_AMOUNT = Rules.<BigDecimal>positiveOrZero()
            .and(Rules.maxDecimalPlaces(FuelPurchase.MONEY_SCALE))
            .and(Rules.max(MAX_MONEY_AMOUNT));

    public static final Validator<FuelPurchaseRequests.UpdatePaymentStatus> UPDATE_PAYMENT =
            Validator.forType(FuelPurchaseRequests.UpdatePaymentStatus.class)
                    .field("paymentStatus", FuelPurchaseRequests.UpdatePaymentStatus::paymentStatus,
                            Rules.notBlank(), Rules.oneOf(PAYMENT_STATUS_NAMES))
                    .field("paidAmount", FuelPurchaseRequests.UpdatePaymentStatus::paidAmount, NON_NEGATIVE_AMOUNT)
                    .field("paymentReference", FuelPurchaseRequests.UpdatePaymentStatus::paymentReference,
                            Rules.maxLength(MAX_PAYMENT_REFERENCE_LENGTH))
                    .objectRule("paidAmount", Rule.of(
                            req -> !PaymentStatus.PARTIALLY_PAID.name().equals(req.paymentStatus())
                                    || (req.paidAmount() != null && req.paidAmount().signum() > 0),
                            "is required and must be greater than 0 when paymentStatus is PARTIALLY_PAID"))
                    .objectRule("paidAmount", Rule.of(
                            req -> !PaymentStatus.UNPAID.name().equals(req.paymentStatus())
                                    || req.paidAmount() == null || req.paidAmount().signum() == 0,
                            "must be 0 or omitted when paymentStatus is UNPAID"))
                    .build();

    private final Validator<FuelPurchaseRequests.Receive> receive;

    public FuelPurchaseValidators(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        Rule<LocalDate> invoiceDate = Rules.<LocalDate>min(EARLIEST_INVOICE_DATE).and(Rules.notInFuture(clock));

        this.receive = Validator.forType(FuelPurchaseRequests.Receive.class)
                .field("supplierId", FuelPurchaseRequests.Receive::supplierId, Rules.notNull(), Rules.min(1L))
                .field("purchaseOrderId", FuelPurchaseRequests.Receive::purchaseOrderId, Rules.min(1L))
                .field("fuelCategoryId", FuelPurchaseRequests.Receive::fuelCategoryId, Rules.min(1L))
                .field("tankId", FuelPurchaseRequests.Receive::tankId, Rules.notNull(), Rules.min(1L))
                .field("invoiceNumber", FuelPurchaseRequests.Receive::invoiceNumber,
                        Rules.notBlank(), Rules.maxLength(FuelPurchase.MAX_INVOICE_LENGTH))
                .field("invoiceDate", FuelPurchaseRequests.Receive::invoiceDate, invoiceDate)
                .field("quantityLitres", FuelPurchaseRequests.Receive::quantityLitres,
                        Rules.notNull(), DomainRules.litres())
                .field("unitPrice", FuelPurchaseRequests.Receive::unitPrice,
                        Rules.notNull(), DomainRules.pricePerLitre())
                .field("taxRate", FuelPurchaseRequests.Receive::taxRate, TAX_RATE)
                .field("paymentStatus", FuelPurchaseRequests.Receive::paymentStatus, Rules.oneOf(PAYMENT_STATUS_NAMES))
                .field("paidAmount", FuelPurchaseRequests.Receive::paidAmount, NON_NEGATIVE_AMOUNT)
                .field("paymentReference", FuelPurchaseRequests.Receive::paymentReference,
                        Rules.maxLength(MAX_PAYMENT_REFERENCE_LENGTH))
                .field("notes", FuelPurchaseRequests.Receive::notes, Rules.maxLength(MAX_NOTES_LENGTH))
                .objectRule("paidAmount", Rule.of(
                        req -> !PaymentStatus.PARTIALLY_PAID.name().equals(req.paymentStatus())
                                || (req.paidAmount() != null && req.paidAmount().signum() > 0),
                        "is required and must be greater than 0 when paymentStatus is PARTIALLY_PAID"))
                .objectRule("paidAmount", Rule.of(
                        req -> !(req.paymentStatus() == null || PaymentStatus.UNPAID.name().equals(req.paymentStatus()))
                                || req.paidAmount() == null || req.paidAmount().signum() == 0,
                        "must be 0 or omitted when paymentStatus is UNPAID"))
                .build();
    }

    public Validator<FuelPurchaseRequests.Receive> receive() {
        return receive;
    }
}
