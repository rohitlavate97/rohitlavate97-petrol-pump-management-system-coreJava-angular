package com.petrolpump.service.sale;

import com.petrolpump.dto.dispenser.DispenserRequests;
import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.dto.nozzle.NozzleRequests;
import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.dto.sale.DailySalesSummaryResponse;
import com.petrolpump.dto.sale.SaleReceiptResponse;
import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.dto.tank.FuelTankRequests;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.StockMovement;
import com.petrolpump.entity.User;
import com.petrolpump.enums.NozzleStatus;
import com.petrolpump.enums.RoleCode;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.exception.AccessDeniedException;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.PaymentMismatchException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.TransientDataAccessException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.InMemoryDispenserRepository;
import com.petrolpump.repository.fuel.InMemoryFuelCategoryRepository;
import com.petrolpump.repository.fuel.InMemoryFuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.InMemoryFuelNozzleRepository;
import com.petrolpump.repository.reading.InMemoryMeterReadingRepository;
import com.petrolpump.repository.reading.InMemoryShiftRepository;
import com.petrolpump.repository.reading.MeterReadingRepository;
import com.petrolpump.repository.sale.InMemoryCustomerRepository;
import com.petrolpump.repository.sale.InMemorySaleRepository;
import com.petrolpump.repository.sale.SaleRepository;
import com.petrolpump.repository.tank.InMemoryFuelTankRepository;
import com.petrolpump.repository.tank.InMemoryStockLedgerRepository;
import com.petrolpump.repository.user.InMemoryUserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.RecordingAuditLogger;
import com.petrolpump.service.dispenser.DefaultDispenserService;
import com.petrolpump.service.fuel.DefaultFuelCategoryService;
import com.petrolpump.service.nozzle.DefaultNozzleService;
import com.petrolpump.service.reading.DefaultMeterReadingService;
import com.petrolpump.service.sale.payment.PaymentStrategies;
import com.petrolpump.service.sale.receipt.SaleReceiptFormatter;
import com.petrolpump.service.tank.DefaultFuelTankService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultSaleServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    /** 2026-12-08 10:00 IST -> Morning shift. */
    private static final Instant MORNING_NOW = Instant.parse("2026-12-08T04:30:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final RequestMetadata METADATA = new RequestMetadata("req-1", "127.0.0.1", "test");
    private static final PageRequest DEFAULT = new PageRequest(0, 20, SaleRepository.SORT_FIELDS.defaultSort());

    private AuthenticatedUser attendant1;
    private AuthenticatedUser attendant2;
    private AuthenticatedUser manager;
    private AuthenticatedUser admin;

    private InMemoryFuelTankRepository tanks;
    private InMemoryStockLedgerRepository ledger;
    private InMemorySaleRepository sales;
    private RecordingAuditLogger audit;
    private DefaultFuelCategoryService fuelService;
    private DefaultNozzleService nozzleService;
    private DefaultMeterReadingService meterReadingService;
    private DefaultSaleService service;

    private long petrolId;
    private long dieselId;
    private long tank1Id;
    private long tank2Id;
    private long nozzle1Id;
    private long nozzle2Id;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(MORNING_NOW, IST);
        InMemoryUserRepository users = new InMemoryUserRepository(clock);
        User u1 = new User("ravi", "ravi@example.in", "$2a$04$hash", "Ravi Kumar");
        u1.grant(RoleCode.EMPLOYEE);
        long r1 = users.save(u1).id();
        User u2 = new User("kiran", "kiran@example.in", "$2a$04$hash", "Kiran Rao");
        u2.grant(RoleCode.EMPLOYEE);
        long r2 = users.save(u2).id();
        User m = new User("asha", "asha@example.in", "$2a$04$hash", "Asha Kulkarni");
        m.grant(RoleCode.MANAGER);
        long mId = users.save(m).id();
        User a = new User("admin", "admin@example.in", "$2a$04$hash", "Station Admin");
        a.grant(RoleCode.ADMIN);
        long aId = users.save(a).id();

        attendant1 = new AuthenticatedUser(r1, "ravi", Set.of(RoleCode.EMPLOYEE));
        attendant2 = new AuthenticatedUser(r2, "kiran", Set.of(RoleCode.EMPLOYEE));
        manager = new AuthenticatedUser(mId, "asha", Set.of(RoleCode.MANAGER));
        admin = new AuthenticatedUser(aId, "admin", Set.of(RoleCode.ADMIN));

        InMemoryCustomerRepository customers = new InMemoryCustomerRepository(clock);
        sales = new InMemorySaleRepository(clock).withCustomers(customers);
        tanks = new InMemoryFuelTankRepository(clock);
        InMemoryFuelCategoryRepository categories = new InMemoryFuelCategoryRepository(clock)
                .inUseWhen(id -> tanks.findAll().stream().anyMatch(t -> t.fuelCategoryId() == id)
                        || sales.existsItemForFuelCategory(id));
        InMemoryFuelPriceHistoryRepository priceHistory = new InMemoryFuelPriceHistoryRepository();
        ledger = new InMemoryStockLedgerRepository();
        InMemoryDispenserRepository dispensers = new InMemoryDispenserRepository(clock);
        InMemoryFuelNozzleRepository nozzles = new InMemoryFuelNozzleRepository(clock);
        InMemoryShiftRepository shifts = new InMemoryShiftRepository();
        InMemoryMeterReadingRepository readings = new InMemoryMeterReadingRepository(clock).withSales(sales);
        audit = new RecordingAuditLogger();
        TransactionOperations tx = TransactionOperations.passThrough();

        fuelService = new DefaultFuelCategoryService(categories, priceHistory, tx, audit, clock);
        DefaultFuelTankService tankService = new DefaultFuelTankService(tanks, ledger, categories, tx, audit, clock);
        DefaultDispenserService dispenserService = new DefaultDispenserService(dispensers, tx, audit);
        nozzleService = new DefaultNozzleService(nozzles, dispensers, tanks, categories, tx, audit);
        meterReadingService = new DefaultMeterReadingService(readings, shifts, nozzles, dispensers, tanks, sales, tx, audit, clock);

        PaymentStrategies strategies = PaymentStrategies.defaults();
        service = new DefaultSaleService(sales, customers, nozzles, dispensers, tanks, categories, shifts, ledger,
                users, strategies, new SaleReceiptFormatter(strategies), tx, audit, clock, "Apex Petrol Pump");

        petrolId = fuelService.create(admin, new FuelCategoryRequests.Create(
                "PETROL", "Petrol", null, new BigDecimal("105.50")), METADATA).id();
        dieselId = fuelService.create(admin, new FuelCategoryRequests.Create(
                "DIESEL", "Diesel", null, new BigDecimal("92.00")), METADATA).id();

        tank1Id = tankService.create(admin, new FuelTankRequests.Create(
                "T1", petrolId, new BigDecimal("20000"), new BigDecimal("1000"), new BigDecimal("500")), METADATA).id();
        tank2Id = tankService.create(admin, new FuelTankRequests.Create(
                "T2", dieselId, new BigDecimal("20000"), new BigDecimal("1000"), new BigDecimal("300")), METADATA).id();

        long d1 = dispenserService.create(admin, new DispenserRequests.Create("D1", "Front", null, null, null), METADATA).id();
        nozzle1Id = nozzleService.create(admin, d1, new NozzleRequests.Create(1, tank1Id, new BigDecimal("1000")), METADATA).id();
        nozzle2Id = nozzleService.create(admin, d1, new NozzleRequests.Create(2, tank2Id, new BigDecimal("2000")), METADATA).id();
    }

    private AuditEvent lastEvent() {
        return audit.events().get(audit.events().size() - 1);
    }

    @Test
    @DisplayName("records multi-nozzle sale at current prices, deducts stock, preserves snapshot after reprice, builds receipt and summary")
    void recordPriceSnapshotReceiptAndSummary() {
        SaleRequests.Create req = new SaleRequests.Create(
                null,
                new SaleRequests.CustomerInfo("Rohan Deshmukh", "9876543210", null, "MH12AB1234"),
                null, null,
                List.of(
                        new SaleRequests.Item(nozzle1Id, new BigDecimal("10.000")),
                        new SaleRequests.Item(nozzle2Id, new BigDecimal("5.000"))),
                List.of(
                        new SaleRequests.PaymentInput("CASH", new BigDecimal("1000.00"), null),
                        new SaleRequests.PaymentInput("UPI", new BigDecimal("515.00"), "UTR-20261208")));

        SaleService.RecordOutcome outcome = service.record(attendant1, "idem-sale-1", req, METADATA);
        assertFalse(outcome.replayed());
        SaleResponse sale = outcome.sale();

        assertEquals(new BigDecimal("1515.00"), sale.totalAmount());
        assertEquals(1L, sale.shiftId());
        assertEquals("Morning", sale.shiftName());
        assertEquals(TODAY, sale.businessDate());
        assertEquals("Rohan Deshmukh", sale.customerName());
        assertEquals(new BigDecimal("105.50"), sale.items().get(0).unitPrice());
        assertEquals(new BigDecimal("490.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());
        assertEquals(new BigDecimal("295.000"), tanks.findById(tank2Id).orElseThrow().currentStockLitres());

        List<StockMovement> saleMovements = ledger.all().stream()
                .filter(m -> m.type() == StockMovementType.SALE && Long.valueOf(sale.id()).equals(m.referenceId()))
                .toList();
        assertEquals(2, saleMovements.size());
        assertEquals(new BigDecimal("-10.000"), saleMovements.get(0).quantityLitres());
        assertEquals("SALE_RECORDED", lastEvent().action());

        // Repricing petrol later does not affect the historical sale snapshot
        fuelService.changePrice(admin, petrolId,
                new FuelCategoryRequests.ChangePrice(new BigDecimal("110.00"), "Midnight hike"), METADATA);
        assertEquals(new BigDecimal("105.50"), service.get(attendant1, sale.id()).items().get(0).unitPrice());

        // Idempotency retry returns the original sale without charging or deducting stock again
        SaleService.RecordOutcome replay = service.record(attendant1, "idem-sale-1", req, METADATA);
        assertTrue(replay.replayed());
        assertEquals(sale.id(), replay.sale().id());
        assertEquals(new BigDecimal("490.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());

        // Receipt renders attendant name and split payments
        SaleReceiptResponse receipt = service.receipt(attendant1, sale.id());
        assertTrue(receipt.text().contains("Ravi Kumar"));
        assertTrue(receipt.text().contains("UTR-20261208"));
        assertTrue(receipt.text().contains("Apex Petrol Pump"));

        // Attendant 2 cannot view attendant 1's sale; manager can view all and summary
        assertThrows(AccessDeniedException.class, () -> service.get(attendant2, sale.id()));
        assertTrue(service.search(attendant2, null, null, null, null, null, null, null, DEFAULT).content().isEmpty());
        assertEquals(1, service.search(manager, null, null, petrolId, SaleStatus.COMPLETED, TODAY, TODAY, "MH12", DEFAULT)
                .totalElements());

        DailySalesSummaryResponse summary = service.dailySummary(TODAY);
        assertEquals(1L, summary.completedCount());
        assertEquals(0L, summary.cancelledCount());
        assertEquals(new BigDecimal("15.000"), summary.totalLitres());
        assertEquals(new BigDecimal("1515.00"), summary.totalAmount());
        assertEquals(2, summary.byFuel().size());
        assertEquals(2, summary.byPaymentMethod().size());
    }

    @Test
    @DisplayName("cancels sale, reverses tank stock with SALE_REVERSAL ledger entries, and protects terminal state")
    void cancelAndReversal() {
        SaleResponse sale = service.record(attendant1, null, new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("20.000"))),
                List.of(new SaleRequests.PaymentInput("CARD", new BigDecimal("2110.00"), "RRN-5544"))), METADATA).sale();

        assertEquals(new BigDecimal("480.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());

        SaleResponse cancelled = service.cancel(manager, sale.id(), new SaleRequests.Cancel("Pump malfunction"), METADATA);
        assertEquals("CANCELLED", cancelled.status());
        assertEquals("Pump malfunction", cancelled.cancellationReason());
        assertEquals(new BigDecimal("500.000"), tanks.findById(tank1Id).orElseThrow().currentStockLitres());

        assertTrue(ledger.all().stream().anyMatch(m -> m.type() == StockMovementType.SALE_REVERSAL
                && new BigDecimal("20.000").equals(m.quantityLitres())
                && Long.valueOf(sale.id()).equals(m.referenceId())));
        assertEquals("SALE_CANCELLED", lastEvent().action());

        assertEquals("INVALID_STATUS_TRANSITION", assertThrows(BusinessRuleException.class, () ->
                service.cancel(manager, sale.id(), new SaleRequests.Cancel("Again"), METADATA)).errorCode());

        // Over-capacity reversal check (top tank up to full capacity)
        FuelTank tank = tanks.findById(tank1Id).orElseThrow();
        tank.applyMovement(new BigDecimal("19500.000"));
        tanks.save(tank);
        SaleResponse fullTankSale = service.record(attendant1, null, new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("10.000"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("1055.00"), null))), METADATA).sale();
        FuelTank topped = tanks.findById(tank1Id).orElseThrow();
        topped.applyMovement(new BigDecimal("10.000"));
        tanks.save(topped);
        assertEquals("CAPACITY_EXCEEDED", assertThrows(BusinessRuleException.class, () ->
                service.cancel(manager, fullTankSale.id(), new SaleRequests.Cancel("Late reversal"), METADATA)).errorCode());
    }

    @Test
    @DisplayName("reconciles closed meter readings against completed POS sales in discrepancy report")
    void meterReadingReconciliation() {
        long readingId = meterReadingService.open(attendant1, nozzle1Id,
                new MeterReadingRequests.Open(1L, TODAY, new BigDecimal("1000.000")), METADATA).id();

        service.record(attendant1, null, new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("40.000"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("4220.00"), null))), METADATA);

        // Dispensed 50.000 L by meter, only 40.000 L billed -> 10.000 L unrecorded variance
        meterReadingService.close(attendant1, readingId, new MeterReadingRequests.Close(new BigDecimal("1050.000")), METADATA);

        PageRequest mrDefault = new PageRequest(0, 20, MeterReadingRepository.SORT_FIELDS.defaultSort());
        List<MeterReadingResponse> discrepancies = meterReadingService.discrepancies(TODAY, TODAY, mrDefault).content();
        assertEquals(1, discrepancies.size());
        assertEquals(new BigDecimal("50.000"), discrepancies.get(0).dispensedLitres());
        assertEquals(new BigDecimal("40.000"), discrepancies.get(0).recordedSalesLitres());
        assertEquals(new BigDecimal("10.000"), discrepancies.get(0).salesVarianceLitres());

        // Billed remaining 10.000 L -> variance disappears
        service.record(attendant1, null, new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("10.000"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("1055.00"), null))), METADATA);
        assertTrue(meterReadingService.discrepancies(TODAY, TODAY, mrDefault).content().isEmpty());
    }

    @Test
    @DisplayName("enforces business guards, idempotency conflict detection, and retries transient failures")
    void guardsAndTransientRetries() {
        assertEquals("INSUFFICIENT_STOCK", assertThrows(BusinessRuleException.class, () ->
                service.record(attendant1, null, new SaleRequests.Create(
                        null, null, 1L, TODAY,
                        List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("500.001"))),
                        List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("52750.11"), null))),
                        METADATA)).errorCode());

        assertEquals(422, assertThrows(PaymentMismatchException.class, () ->
                service.record(attendant1, null, new SaleRequests.Create(
                        null, null, 1L, TODAY,
                        List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("10.000"))),
                        List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("1054.00"), null))),
                        METADATA)).status());

        nozzleService.changeStatus(manager, nozzle1Id, NozzleStatus.MAINTENANCE, METADATA);
        assertEquals("NOZZLE_NOT_IN_SERVICE", assertThrows(BusinessRuleException.class, () ->
                service.record(attendant1, null, new SaleRequests.Create(
                        null, null, 1L, TODAY,
                        List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("10.000"))),
                        List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("1055.00"), null))),
                        METADATA)).errorCode());
        nozzleService.changeStatus(manager, nozzle1Id, NozzleStatus.ACTIVE, METADATA);

        // Idempotency key reuse with a different payload returns 409 IDEMPOTENCY_KEY_REUSE
        service.record(attendant1, "same-key", new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("10.000"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("1055.00"), null))), METADATA);
        assertEquals("IDEMPOTENCY_KEY_REUSE", assertThrows(BusinessRuleException.class, () ->
                service.record(attendant1, "same-key", new SaleRequests.Create(
                        null, null, 1L, TODAY,
                        List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("20.000"))),
                        List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("2110.00"), null))),
                        METADATA)).errorCode());

        assertThrows(ValidationException.class, () -> service.record(attendant1, null, new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(
                        new SaleRequests.Item(nozzle1Id, new BigDecimal("5")),
                        new SaleRequests.Item(nozzle1Id, new BigDecimal("5"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("1055.00"), null))), METADATA));
        assertThrows(BadRequestException.class, () -> service.record(attendant1, "   ", new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(nozzle1Id, new BigDecimal("1"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("105.50"), null))), METADATA));
        assertThrows(ResourceNotFoundException.class, () -> service.get(manager, 999L));

        // Transient retry test: fail twice with TransientDataAccessException, succeed on 3rd try
        Clock clock = Clock.fixed(MORNING_NOW, IST);
        AtomicInteger attempts = new AtomicInteger();
        TransactionOperations flakyTx = new TransactionOperations() {
            @Override
            public <T> T inTransaction(Supplier<T> work) {
                if (attempts.incrementAndGet() <= 2) {
                    throw new TransientDataAccessException("deadlock detected", null);
                }
                return work.get();
            }

            @Override
            public <T> T inTransaction(com.petrolpump.repository.jdbc.TransactionManager.Isolation isolation, Supplier<T> work) {
                return inTransaction(work);
            }

            @Override
            public void runInTransaction(Runnable work) {
                work.run();
            }
        };
        InMemoryCustomerRepository flakyCustomers = new InMemoryCustomerRepository(clock);
        InMemoryFuelCategoryRepository flakyCategories = new InMemoryFuelCategoryRepository(clock);
        long fuel = fuelService.create(admin, new FuelCategoryRequests.Create(
                "SPEED", "Speed Petrol", null, new BigDecimal("112.00")), METADATA).id();
        // Rebuild cleanly sharing same tanks/nozzles/shifts via flakyTx
        DefaultSaleService retryingService = new DefaultSaleService(
                sales, flakyCustomers,
                new InMemoryFuelNozzleRepository(clock) {{
                    save(new com.petrolpump.entity.FuelNozzle(1L, 1, tank1Id, new BigDecimal("100")));
                }},
                new InMemoryDispenserRepository(clock) {{
                    save(new com.petrolpump.entity.Dispenser("D1", "Front", null, null, null));
                }},
                tanks,
                flakyCategories,
                new InMemoryShiftRepository(), ledger, null,
                PaymentStrategies.defaults(), new SaleReceiptFormatter(PaymentStrategies.defaults()),
                flakyTx, audit, clock, "Apex", 3);
        flakyCategories.save(new com.petrolpump.entity.FuelCategory("PETROL", "Petrol", null, new BigDecimal("105.50")));
        assertEquals(fuel > 0, true);
        SaleResponse retried = retryingService.record(attendant1, null, new SaleRequests.Create(
                null, null, 1L, TODAY,
                List.of(new SaleRequests.Item(1L, new BigDecimal("2.000"))),
                List.of(new SaleRequests.PaymentInput("CASH", new BigDecimal("211.00"), null))), METADATA).sale();
        assertEquals(3, attempts.get());
        assertEquals(new BigDecimal("211.00"), retried.totalAmount());
    }
}
