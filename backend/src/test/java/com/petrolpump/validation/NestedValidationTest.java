package com.petrolpump.validation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NestedValidationTest {

    record Customer(String name, String phone) {
    }

    record SaleItem(Long nozzleId, BigDecimal quantityLitres) {
    }

    record CreateSale(Customer customer, List<SaleItem> items) {
    }

    private static final Validator<Customer> CUSTOMER = Validator.forType(Customer.class)
            .field("name", Customer::name, Rules.notBlank())
            .field("phone", Customer::phone, DomainRules.indianMobile())
            .build();

    private static final Validator<SaleItem> ITEM = Validator.forType(SaleItem.class)
            .field("nozzleId", SaleItem::nozzleId, Rules.notNull(), Rules.min(1L))
            .field("quantityLitres", SaleItem::quantityLitres, Rules.notNull(), DomainRules.litres())
            .build();

    private static final Validator<CreateSale> SALE = Validator.forType(CreateSale.class)
            .nested("customer", CreateSale::customer, CUSTOMER)
            .field("items", CreateSale::items, Rules.notEmpty(), Rules.maxSize(10))
            .each("items", CreateSale::items, ITEM)
            .build();

    private static SaleItem item(long nozzle, String litres) {
        return new SaleItem(nozzle, new BigDecimal(litres));
    }

    @Test
    @DisplayName("a valid nested object graph has no errors")
    void valid() {
        assertTrue(SALE.validate(new CreateSale(new Customer("Asha", "9876543210"),
                List.of(item(1, "10.500"), item(2, "5")))).isValid());
    }

    @Test
    @DisplayName("nested and indexed paths point at the exact field")
    void paths() {
        ValidationResult result = SALE.validate(new CreateSale(
                new Customer("", "12345"),
                List.of(item(1, "10"), item(0, "2.5"), item(3, "1.2345"))));

        assertEquals(List.of(
                new FieldError("customer.name", "must not be blank", ""),
                new FieldError("customer.phone", "must be a 10-digit Indian mobile number starting with 6-9", "12345"),
                new FieldError("items[1].nozzleId", "must be at least 1", 0L),
                new FieldError("items[2].quantityLitres", "must have at most 3 decimal places", new BigDecimal("1.2345"))),
                result.errors());
    }

    @Test
    @DisplayName("null nested object is skipped; empty list is reported once by the field rule")
    void absentParts() {
        ValidationResult result = SALE.validate(new CreateSale(null, List.of()));

        assertEquals(List.of(new FieldError("items", "must not be empty", List.of())), result.errors());
    }

    @Test
    @DisplayName("null list elements are reported with their index")
    void nullElements() {
        ValidationResult result = SALE.validate(new CreateSale(null, Arrays.asList(item(1, "1"), null)));

        assertEquals(List.of(new FieldError("items[1]", "must not be null", null)), result.errors());
    }

    @Test
    @DisplayName("validators nest more than one level deep")
    void deepNesting() {
        record Order(CreateSale sale) {
        }
        Validator<Order> order = Validator.forType(Order.class).nested("sale", Order::sale, SALE).build();

        ValidationResult result = order.validate(new Order(new CreateSale(null, List.of(item(1, "-1")))));

        assertEquals("sale.items[0].quantityLitres", result.errors().get(0).field());
    }
}
