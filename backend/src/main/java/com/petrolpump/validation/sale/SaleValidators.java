package com.petrolpump.validation.sale;

import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.entity.Payment;
import com.petrolpump.entity.Sale;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.service.sale.payment.PaymentStrategy;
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
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Validation rules for recording and cancelling fuel sales; needs {@link Clock} for {@code businessDate}. */
public final class SaleValidators {

    public static final LocalDate EARLIEST_SALE_DATE = LocalDate.of(2000, 1, 1);
    public static final Pattern VEHICLE_NUMBER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9 -]{2,19}");
    private static final BigDecimal MAX_MONEY_AMOUNT = new BigDecimal("999999999999.99");

    private static final Set<String> PAYMENT_METHOD_NAMES = Arrays.stream(PaymentMethod.values())
            .map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    private static final Rule<BigDecimal> MONEY_AMOUNT = Rules.positive()
            .and(Rules.maxDecimalPlaces(Payment.MONEY_SCALE))
            .and(Rules.max(MAX_MONEY_AMOUNT));

    private static final Rule<String> REASON_LENGTH = Rule.of(value -> {
        String trimmed = value.strip();
        int len = trimmed.codePointCount(0, trimmed.length());
        return len >= Sale.MIN_CANCEL_REASON_LENGTH && len <= Sale.MAX_CANCEL_REASON_LENGTH;
    }, "must be between " + Sale.MIN_CANCEL_REASON_LENGTH + " and " + Sale.MAX_CANCEL_REASON_LENGTH + " characters");

    private static final Validator<SaleRequests.CustomerInfo> CUSTOMER =
            Validator.forType(SaleRequests.CustomerInfo.class)
                    .field("name", SaleRequests.CustomerInfo::name, Rules.notBlank(), Rules.length(2, 100))
                    .field("phone", SaleRequests.CustomerInfo::phone, Rules.notNull(), DomainRules.indianMobile())
                    .field("email", SaleRequests.CustomerInfo::email, DomainRules.email())
                    .field("vehicleNumber", SaleRequests.CustomerInfo::vehicleNumber,
                            Rules.matches(VEHICLE_NUMBER, "must be 3-20 letters, digits, spaces or '-'"))
                    .build();

    private static final Validator<SaleRequests.Item> ITEM =
            Validator.forType(SaleRequests.Item.class)
                    .field("nozzleId", SaleRequests.Item::nozzleId, Rules.notNull(), Rules.min(1L))
                    .field("quantityLitres", SaleRequests.Item::quantityLitres, Rules.notNull(), DomainRules.litres())
                    .build();

    private static final Validator<SaleRequests.PaymentInput> PAYMENT_INPUT =
            Validator.forType(SaleRequests.PaymentInput.class)
                    .field("method", SaleRequests.PaymentInput::method, Rules.notBlank(), Rules.oneOf(PAYMENT_METHOD_NAMES))
                    .field("amount", SaleRequests.PaymentInput::amount, Rules.notNull(), MONEY_AMOUNT)
                    .field("referenceNumber", SaleRequests.PaymentInput::referenceNumber,
                            Rules.maxLength(Payment.MAX_REFERENCE_LENGTH))
                    .objectRule("referenceNumber", Rule.of(
                            input -> !requiresExternalReference(input.method()) || hasValidReference(input.referenceNumber()),
                            "is required (" + PaymentStrategy.MIN_EXTERNAL_REFERENCE_LENGTH + "-"
                                    + Payment.MAX_REFERENCE_LENGTH + " characters) for UPI and CARD payments"))
                    .build();

    public static final Validator<SaleRequests.Cancel> CANCEL =
            Validator.forType(SaleRequests.Cancel.class)
                    .field("reason", SaleRequests.Cancel::reason, Rules.notBlank(), REASON_LENGTH)
                    .build();

    private final Validator<SaleRequests.Create> create;

    public SaleValidators(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        Rule<LocalDate> businessDate = Rules.<LocalDate>min(EARLIEST_SALE_DATE).and(Rules.notInFuture(clock));

        this.create = Validator.forType(SaleRequests.Create.class)
                .field("customerId", SaleRequests.Create::customerId, Rules.min(1L))
                .nested("customer", SaleRequests.Create::customer, CUSTOMER)
                .objectRule("customer", Rule.of(
                        req -> !(req.customerId() != null && req.customer() != null),
                        "must not be provided together with customerId"))
                .field("shiftId", SaleRequests.Create::shiftId, Rules.min(1L))
                .field("businessDate", SaleRequests.Create::businessDate, businessDate)
                .field("items", SaleRequests.Create::items, Rules.notNull(), Rules.notEmpty(),
                        Rules.maxSize(Sale.MAX_ITEMS))
                .each("items", SaleRequests.Create::items, ITEM)
                .field("payments", SaleRequests.Create::payments, Rules.notNull(), Rules.notEmpty(),
                        Rules.maxSize(Sale.MAX_PAYMENTS))
                .each("payments", SaleRequests.Create::payments, PAYMENT_INPUT)
                .build();
    }

    public Validator<SaleRequests.Create> create() {
        return create;
    }

    private static boolean requiresExternalReference(String method) {
        if (method == null || !PAYMENT_METHOD_NAMES.contains(method)) {
            return false;
        }
        return PaymentMethod.valueOf(method).requiresReference();
    }

    private static boolean hasValidReference(String referenceNumber) {
        if (referenceNumber == null || referenceNumber.isBlank()) {
            return false;
        }
        String trimmed = referenceNumber.strip();
        return trimmed.length() >= PaymentStrategy.MIN_EXTERNAL_REFERENCE_LENGTH
                && trimmed.length() <= Payment.MAX_REFERENCE_LENGTH;
    }
}
