package com.petrolpump.dto.sale;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Request payloads for recording and cancelling fuel sales. */
public final class SaleRequests {

    private SaleRequests() {
        throw new AssertionError("Holder class");
    }

    /** Optional walk-in customer details recorded (or matched by phone) alongside a sale. */
    public record CustomerInfo(String name, String phone, String email, String vehicleNumber) {
    }

    /**
     * One nozzle dispensed in the sale. Unit price is never supplied by the client: it is read
     * from the nozzle's fuel category inside the transaction.
     */
    public record Item(Long nozzleId, BigDecimal quantityLitres) {
    }

    /** One tender inside a single or split payment. */
    public record PaymentInput(String method, BigDecimal amount, String referenceNumber) {
    }

    /**
     * {@code POST /sales}.
     *
     * @param customerId   optional existing customer id (mutually exclusive with {@code customer})
     * @param customer     optional inline walk-in customer (upserted by phone)
     * @param shiftId      optional; defaults to the shift active at the sale instant
     * @param businessDate optional; defaults to the shift's business date at the sale instant
     */
    public record Create(Long customerId, CustomerInfo customer, Long shiftId, LocalDate businessDate,
                         List<Item> items, List<PaymentInput> payments) {
    }

    /** {@code POST /sales/{id}/cancel}. */
    public record Cancel(String reason) {
    }
}
