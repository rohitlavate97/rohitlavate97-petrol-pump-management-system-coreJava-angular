package com.petrolpump.validation.purchasing;

import com.petrolpump.dto.purchasing.PurchaseOrderRequests;
import com.petrolpump.entity.PurchaseOrder;
import com.petrolpump.entity.PurchaseOrderItem;
import com.petrolpump.enums.PurchaseOrderStatus;
import com.petrolpump.validation.DomainRules;
import com.petrolpump.validation.Rule;
import com.petrolpump.validation.Rules;
import com.petrolpump.validation.Validator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Validation for purchase order endpoints; needs the application {@link Clock} for {@code orderDate}. */
public final class PurchaseOrderValidators {

    public static final Pattern PO_NUMBER = Pattern.compile("[A-Z0-9][A-Z0-9_-]{1,29}");
    public static final LocalDate EARLIEST_ORDER_DATE = LocalDate.of(2000, 1, 1);
    public static final int MIN_REASON_LENGTH = 3;
    public static final int MAX_REASON_LENGTH = 500;

    private static final Rule<String> PO_NUMBER_RULE = Rules.matches(PO_NUMBER,
            "must be 2-30 upper-case letters, digits, '_' or '-', starting with a letter or digit");
    private static final Rule<BigDecimal> TAX_RATE = Rules.<BigDecimal>positiveOrZero()
            .and(Rules.maxDecimalPlaces(PurchaseOrderItem.MONEY_SCALE))
            .and(Rules.max(PurchaseOrderItem.MAX_TAX_RATE));
    private static final Rule<String> REASON_LENGTH = Rule.of(value -> {
        String trimmed = value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        return length >= MIN_REASON_LENGTH && length <= MAX_REASON_LENGTH;
    }, "must be between " + MIN_REASON_LENGTH + " and " + MAX_REASON_LENGTH + " characters");

    private static final Validator<PurchaseOrderRequests.Item> ITEM = Validator.forType(PurchaseOrderRequests.Item.class)
            .field("fuelCategoryId", PurchaseOrderRequests.Item::fuelCategoryId, Rules.notNull(), Rules.min(1L))
            .field("quantityLitres", PurchaseOrderRequests.Item::quantityLitres, Rules.notNull(), DomainRules.litres())
            .field("unitPrice", PurchaseOrderRequests.Item::unitPrice, Rules.notNull(), DomainRules.pricePerLitre())
            .field("taxRate", PurchaseOrderRequests.Item::taxRate, TAX_RATE)
            .build();

    public static final Validator<PurchaseOrderRequests.ChangeStatus> CHANGE_STATUS =
            Validator.forType(PurchaseOrderRequests.ChangeStatus.class)
                    .field("status", PurchaseOrderRequests.ChangeStatus::status, Rules.notBlank(),
                            Rules.oneOf(Arrays.stream(PurchaseOrderStatus.values()).map(Enum::name)
                                    .collect(Collectors.toUnmodifiableSet())))
                    .field("reason", PurchaseOrderRequests.ChangeStatus::reason, Rules.maxLength(MAX_REASON_LENGTH))
                    .objectRule("reason", Rule.of(req -> !PurchaseOrderStatus.CANCELLED.name().equals(req.status())
                            || (req.reason() != null && !req.reason().isBlank() && REASON_LENGTH.check(req.reason()).isEmpty()),
                            "is required (3-500 characters) when cancelling a purchase order"))
                    .build();

    private final Validator<PurchaseOrderRequests.Create> create;
    private final Validator<PurchaseOrderRequests.Update> update;

    public PurchaseOrderValidators(Clock clock) {
        Objects.requireNonNull(clock, "clock");
        Rule<LocalDate> orderDate = Rules.<LocalDate>min(EARLIEST_ORDER_DATE).and(Rules.notInFuture(clock));
        Rule<LocalDate> deliveryDate = Rules.min(EARLIEST_ORDER_DATE);

        this.create = Validator.forType(PurchaseOrderRequests.Create.class)
                .field("poNumber", PurchaseOrderRequests.Create::poNumber, PO_NUMBER_RULE)
                .field("supplierId", PurchaseOrderRequests.Create::supplierId, Rules.notNull(), Rules.min(1L))
                .field("orderDate", PurchaseOrderRequests.Create::orderDate, orderDate)
                .field("expectedDeliveryDate", PurchaseOrderRequests.Create::expectedDeliveryDate, deliveryDate)
                .field("notes", PurchaseOrderRequests.Create::notes, Rules.maxLength(MAX_REASON_LENGTH))
                .field("items", PurchaseOrderRequests.Create::items, Rules.notNull(), Rules.notEmpty(),
                        Rules.maxSize(PurchaseOrder.MAX_ITEMS))
                .each("items", PurchaseOrderRequests.Create::items, ITEM)
                .objectRule("expectedDeliveryDate", Rule.of(
                        req -> req.orderDate() == null || req.expectedDeliveryDate() == null
                                || !req.expectedDeliveryDate().isBefore(req.orderDate()),
                        "must not be before orderDate"))
                .build();

        this.update = Validator.forType(PurchaseOrderRequests.Update.class)
                .field("supplierId", PurchaseOrderRequests.Update::supplierId, Rules.notNull(), Rules.min(1L))
                .field("orderDate", PurchaseOrderRequests.Update::orderDate, orderDate)
                .field("expectedDeliveryDate", PurchaseOrderRequests.Update::expectedDeliveryDate, deliveryDate)
                .field("notes", PurchaseOrderRequests.Update::notes, Rules.maxLength(MAX_REASON_LENGTH))
                .field("items", PurchaseOrderRequests.Update::items, Rules.notNull(), Rules.notEmpty(),
                        Rules.maxSize(PurchaseOrder.MAX_ITEMS))
                .each("items", PurchaseOrderRequests.Update::items, ITEM)
                .objectRule("expectedDeliveryDate", Rule.of(
                        req -> req.orderDate() == null || req.expectedDeliveryDate() == null
                                || !req.expectedDeliveryDate().isBefore(req.orderDate()),
                        "must not be before orderDate"))
                .build();
    }

    public Validator<PurchaseOrderRequests.Create> create() {
        return create;
    }

    public Validator<PurchaseOrderRequests.Update> update() {
        return update;
    }
}
