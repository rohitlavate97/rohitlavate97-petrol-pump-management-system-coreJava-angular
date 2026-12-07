package com.petrolpump.service.sale;

import com.petrolpump.dto.sale.DailySalesSummaryResponse;
import com.petrolpump.dto.sale.SaleReceiptResponse;
import com.petrolpump.dto.sale.SaleRequests;
import com.petrolpump.dto.sale.SaleResponse;
import com.petrolpump.entity.Customer;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.Payment;
import com.petrolpump.entity.Sale;
import com.petrolpump.entity.SaleItem;
import com.petrolpump.entity.Shift;
import com.petrolpump.entity.User;
import com.petrolpump.enums.Permission;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.enums.StockMovementType;
import com.petrolpump.exception.AccessDeniedException;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.TransientDataAccessException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.mapper.NozzleMapper;
import com.petrolpump.mapper.SaleMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.DispenserRepository;
import com.petrolpump.repository.fuel.FuelCategoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.FuelNozzleRepository;
import com.petrolpump.repository.reading.ShiftRepository;
import com.petrolpump.repository.sale.CustomerRepository;
import com.petrolpump.repository.sale.SaleRepository;
import com.petrolpump.repository.tank.FuelTankRepository;
import com.petrolpump.repository.tank.StockLedgerRepository;
import com.petrolpump.repository.user.UserRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.service.sale.payment.PaymentStrategies;
import com.petrolpump.service.sale.receipt.SaleReceiptFormatter;
import com.petrolpump.validation.FieldError;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Default {@link SaleService}.
 *
 * <p><b>Lock order.</b> Writes always lock tanks in ascending {@code fuel_tanks.id} order before
 * nozzles in ascending {@code fuel_nozzles.id} order (and existing sales on cancel), matching
 * {@code FuelTank -> FuelNozzle} across the rest of the application so multi-tank and concurrent
 * sales never deadlock.
 *
 * <p><b>Transient retries &amp; idempotency.</b> Deadlocks or serialization failures
 * ({@link TransientDataAccessException}) are automatically retried up to {@code maxTransientRetries}
 * times in fresh transactions, while {@code Idempotency-Key} replays return the original sale.
 */
public final class DefaultSaleService implements SaleService {

    public static final int DEFAULT_MAX_RETRIES = 3;
    public static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;

    private final SaleRepository sales;
    private final CustomerRepository customers;
    private final FuelNozzleRepository nozzles;
    private final DispenserRepository dispensers;
    private final FuelTankRepository tanks;
    private final FuelCategoryRepository categories;
    private final ShiftRepository shifts;
    private final StockLedgerRepository ledger;
    private final UserRepository users;
    private final PaymentStrategies paymentStrategies;
    private final SaleReceiptFormatter receiptFormatter;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;
    private final String stationName;
    private final int maxTransientRetries;

    public DefaultSaleService(SaleRepository sales, CustomerRepository customers, FuelNozzleRepository nozzles,
                              DispenserRepository dispensers, FuelTankRepository tanks,
                              FuelCategoryRepository categories, ShiftRepository shifts, StockLedgerRepository ledger,
                              UserRepository users, PaymentStrategies paymentStrategies,
                              SaleReceiptFormatter receiptFormatter, TransactionOperations transactions,
                              AuditLogger auditLogger, Clock clock, String stationName) {
        this(sales, customers, nozzles, dispensers, tanks, categories, shifts, ledger, users,
                paymentStrategies, receiptFormatter, transactions, auditLogger, clock, stationName, DEFAULT_MAX_RETRIES);
    }

    public DefaultSaleService(SaleRepository sales, CustomerRepository customers, FuelNozzleRepository nozzles,
                              DispenserRepository dispensers, FuelTankRepository tanks,
                              FuelCategoryRepository categories, ShiftRepository shifts, StockLedgerRepository ledger,
                              UserRepository users, PaymentStrategies paymentStrategies,
                              SaleReceiptFormatter receiptFormatter, TransactionOperations transactions,
                              AuditLogger auditLogger, Clock clock, String stationName, int maxTransientRetries) {
        if (maxTransientRetries < 1) {
            throw new IllegalArgumentException("maxTransientRetries must be at least 1");
        }
        this.sales = Objects.requireNonNull(sales, "sales");
        this.customers = Objects.requireNonNull(customers, "customers");
        this.nozzles = Objects.requireNonNull(nozzles, "nozzles");
        this.dispensers = Objects.requireNonNull(dispensers, "dispensers");
        this.tanks = Objects.requireNonNull(tanks, "tanks");
        this.categories = Objects.requireNonNull(categories, "categories");
        this.shifts = Objects.requireNonNull(shifts, "shifts");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.users = users;
        this.paymentStrategies = Objects.requireNonNull(paymentStrategies, "paymentStrategies");
        this.receiptFormatter = Objects.requireNonNull(receiptFormatter, "receiptFormatter");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.stationName = Objects.requireNonNull(stationName, "stationName");
        this.maxTransientRetries = maxTransientRetries;
    }

    @Override
    public RecordOutcome record(AuthenticatedUser actor, String rawIdempotencyKey, SaleRequests.Create request,
                                RequestMetadata metadata) {
        String idempotencyKey = normalizeIdempotencyKey(rawIdempotencyKey);
        String requestHash = idempotencyKey == null ? null : canonicalHash(actor, request);

        if (idempotencyKey != null) {
            Optional<Sale> existing = sales.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return replayIfMatching(existing.get(), idempotencyKey, requestHash);
            }
        }

        validateDistinctNozzles(request.items());

        return executeWithRetry(() -> {
            try {
                return transactions.inTransaction(() -> recordOnce(actor, idempotencyKey, requestHash, request, metadata));
            } catch (DataIntegrityViolationException e) {
                if (idempotencyKey != null
                        && e.kind() == DataIntegrityViolationException.Kind.UNIQUE
                        && "sales_idempotency_key".equals(e.constraint())) {
                    // Caught outside inTransaction so PostgreSQL rolls back first before reading the winner.
                    Sale winner = sales.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> e);
                    return replayIfMatching(winner, idempotencyKey, requestHash);
                }
                throw e;
            }
        });
    }

    private RecordOutcome recordOnce(AuthenticatedUser actor, String idempotencyKey, String requestHash,
                                     SaleRequests.Create request, RequestMetadata metadata) {
        Instant saleTime = now();
        Shift shift = resolveShift(request.shiftId(), saleTime);
        LocalDate businessDate = request.businessDate() != null
                ? request.businessDate()
                : shift.businessDateAt(saleTime.atZone(clock.getZone()));

        // Resolve initial nozzle->tank mapping before locking so we lock tanks strictly in ascending id order.
        List<Long> nozzleIds = request.items().stream().map(SaleRequests.Item::nozzleId).toList();
        Map<Long, FuelNozzle> snapshotNozzles = new HashMap<>();
        TreeSet<Long> tankIdsAsc = new TreeSet<>();
        for (int i = 0; i < nozzleIds.size(); i++) {
            long nozzleId = nozzleIds.get(i);
            int idx = i;
            FuelNozzle nozzle = nozzles.findById(nozzleId)
                    .orElseThrow(() -> missingField("items[" + idx + "].nozzleId"));
            snapshotNozzles.put(nozzleId, nozzle);
            tankIdsAsc.add(nozzle.tankId());
        }

        // 1. Lock tanks in ascending id order (matching FuelTank -> FuelNozzle global lock hierarchy).
        Map<Long, FuelTank> lockedTanks = new LinkedHashMap<>();
        for (Long tankId : tankIdsAsc) {
            FuelTank tank = tanks.findByIdForUpdate(tankId)
                    .orElseThrow(() -> new BusinessRuleException("NOZZLE_NOT_IN_SERVICE",
                            "Tank #" + tankId + " feeding requested nozzle is no longer available"));
            lockedTanks.put(tankId, tank);
        }

        // 2. Lock nozzles in ascending id order and confirm their tank did not move before lock acquisition.
        TreeSet<Long> nozzleIdsAsc = new TreeSet<>(nozzleIds);
        Map<Long, FuelNozzle> lockedNozzles = new LinkedHashMap<>();
        for (Long nozzleId : nozzleIdsAsc) {
            FuelNozzle locked = nozzles.findByIdForUpdate(nozzleId)
                    .orElseThrow(() -> new BusinessRuleException("NOZZLE_NOT_IN_SERVICE",
                            "Nozzle #" + nozzleId + " is no longer available"));
            if (locked.tankId() != snapshotNozzles.get(nozzleId).tankId()) {
                throw new TransientDataAccessException("Nozzle #" + nozzleId + " changed tank concurrently; retry", null);
            }
            lockedNozzles.put(nozzleId, locked);
        }

        Map<Long, Dispenser> dispenserMap = loadDispensers(lockedNozzles.values());
        Map<Long, FuelCategory> categoryMap = categoriesById();

        // 3. Validate nozzle/dispenser/tank/category states, aggregate per-tank volume, snapshot unit prices.
        Map<Long, BigDecimal> requestedByTank = new LinkedHashMap<>();
        List<SaleItem> builtItems = new ArrayList<>(request.items().size());
        for (int i = 0; i < request.items().size(); i++) {
            SaleRequests.Item reqItem = request.items().get(i);
            FuelNozzle nozzle = lockedNozzles.get(reqItem.nozzleId());
            FuelTank tank = lockedTanks.get(nozzle.tankId());
            Dispenser dispenser = dispenserMap.get(nozzle.dispenserId());
            String label = NozzleMapper.label(dispenser == null ? "?" : dispenser.code(), nozzle.nozzleNumber());
            FuelCategory category = categoryMap.get(tank.fuelCategoryId());
            if (category == null || !category.isActive()) {
                throw new BusinessRuleException("FUEL_CATEGORY_INACTIVE",
                        "Fuel category for nozzle " + label + " is inactive and cannot be sold");
            }
            if (dispenser == null || !NozzleMapper.canDispense(nozzle, dispenser, tank)) {
                throw new BusinessRuleException("NOZZLE_NOT_IN_SERVICE",
                        "Nozzle " + label + " is not in service (check nozzle, dispenser and tank)");
            }
            requestedByTank.merge(tank.id(), reqItem.quantityLitres(), BigDecimal::add);
            builtItems.add(SaleItem.of(i + 1, nozzle.id(), tank.id(), category.id(),
                    reqItem.quantityLitres(), category.pricePerLitre()));
        }

        for (Map.Entry<Long, BigDecimal> entry : requestedByTank.entrySet()) {
            FuelTank tank = lockedTanks.get(entry.getKey());
            if (tank.currentStockLitres().compareTo(entry.getValue()) < 0) {
                throw new BusinessRuleException("INSUFFICIENT_STOCK",
                        "Tank " + tank.tankNumber() + " holds only " + tank.currentStockLitres()
                                + " L, below requested " + entry.getValue() + " L");
            }
        }

        BigDecimal totalAmount = builtItems.stream()
                .map(SaleItem::lineAmount)
                .reduce(BigDecimal.ZERO.setScale(SaleItem.MONEY_SCALE), BigDecimal::add);
        List<Payment> payments = paymentStrategies.buildAndVerify(request.payments(), totalAmount, saleTime);

        Customer customer = resolveOrCreateCustomer(request.customerId(), request.customer());
        String saleNumber = sales.nextSaleNumber(businessDate);
        Sale sale = new Sale(saleNumber, idempotencyKey, requestHash, saleTime, businessDate,
                customer == null ? null : customer.id(), null, shift.id(), actor.userId(),
                builtItems, payments);
        Sale saved = sales.save(sale);

        // 4. Deduct each tank sequentially per item so running ledger balance_after_litres stays exact.
        for (SaleItem item : saved.items()) {
            FuelTank tank = lockedTanks.get(item.tankId());
            tank.applyMovement(item.quantityLitres().negate());
            ledger.append(tank.id(), StockMovementType.SALE, item.quantityLitres().negate(),
                    tank.currentStockLitres(), "Sale " + saved.saleNumber() + " (nozzle #" + item.nozzleId() + ")",
                    "SALE", saved.id(), actor.userId(), saleTime);
        }
        for (FuelTank tank : lockedTanks.values()) {
            tanks.save(tank);
        }

        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("saleNumber", saved.saleNumber());
        auditDetails.put("shiftId", saved.shiftId());
        auditDetails.put("businessDate", saved.businessDate().toString());
        auditDetails.put("totalAmount", saved.totalAmount());
        auditDetails.put("itemCount", saved.items().size());
        auditDetails.put("paymentMethods", saved.payments().stream().map(p -> p.method().name()).distinct().toList());
        if (customer != null) {
            auditDetails.put("customerId", customer.id());
        }
        auditLogger.record(new AuditEvent("SALE_RECORDED", "Sale", saved.id(), actor.userId(), auditDetails, metadata));

        return new RecordOutcome(toResponse(saved, customer, shift, dispenserMap, lockedNozzles, lockedTanks, categoryMap),
                false);
    }

    @Override
    public SaleResponse get(AuthenticatedUser actor, long id) {
        Sale sale = sales.findById(id).orElseThrow(() -> notFound(id));
        requireCanView(actor, sale);
        return toResponse(sale);
    }

    @Override
    public SaleReceiptResponse receipt(AuthenticatedUser actor, long id) {
        Sale sale = sales.findById(id).orElseThrow(() -> notFound(id));
        requireCanView(actor, sale);
        SaleResponse response = toResponse(sale);
        String attendantName = users == null ? "User #" + sale.createdBy()
                : users.findById(sale.createdBy()).map(User::fullName).orElse("User #" + sale.createdBy());
        String text = receiptFormatter.format(stationName, response, attendantName, clock.getZone());
        return new SaleReceiptResponse(
                response.id(), response.saleNumber(), response.status(), stationName,
                response.saleTime(), response.businessDate(), response.shiftName(), attendantName,
                response.customerName(), response.customerPhone(), response.customerVehicleNumber(),
                response.items(), response.payments(), response.totalAmount(),
                response.cancellationReason(), text);
    }

    @Override
    public Page<SaleResponse> search(AuthenticatedUser actor, Long customerId, Long shiftId, Long fuelCategoryId,
                                     SaleStatus status, LocalDate from, LocalDate to, String term, PageRequest request) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("Query parameter 'from' (" + from + ") must not be after 'to' (" + to + ")");
        }
        Long createdByFilter = actor.hasPermission(Permission.SALE_READ_ALL) ? null : actor.userId();
        Page<Sale> page = sales.search(createdByFilter, customerId, shiftId, fuelCategoryId, status,
                from, to, term, request);
        if (page.content().isEmpty()) {
            return page.map(ignored -> null);
        }
        Map<Long, Shift> shiftMap = shiftsById();
        Map<Long, Customer> customerMap = customers.findByIds(
                page.content().stream().map(Sale::customerId).filter(Objects::nonNull).toList());
        Map<Long, FuelCategory> categoryMap = categoriesById();
        Map<Long, FuelTank> tankMap = tanksById();
        Map<Long, FuelNozzle> nozzleMap = nozzlesById();
        Map<Long, Dispenser> dispenserMap = dispensersById();

        return page.map(sale -> SaleMapper.toResponse(
                sale, shiftMap, customerMap, nozzleMap, dispenserMap, tankMap, categoryMap));
    }

    @Override
    public SaleResponse cancel(AuthenticatedUser actor, long id, SaleRequests.Cancel request, RequestMetadata metadata) {
        return executeWithRetry(() -> transactions.inTransaction(() -> cancelOnce(actor, id, request, metadata)));
    }

    private SaleResponse cancelOnce(AuthenticatedUser actor, long id, SaleRequests.Cancel request,
                                    RequestMetadata metadata) {
        Sale snapshot = sales.findById(id).orElseThrow(() -> notFound(id));
        TreeSet<Long> tankIdsAsc = snapshot.items().stream()
                .map(SaleItem::tankId)
                .collect(Collectors.toCollection(TreeSet::new));

        // Lock tanks in ascending id order before locking the sale row.
        Map<Long, FuelTank> lockedTanks = new LinkedHashMap<>();
        for (Long tankId : tankIdsAsc) {
            tanks.findByIdForUpdate(tankId).ifPresent(tank -> lockedTanks.put(tankId, tank));
        }
        Sale sale = sales.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
        if (!sale.status().canCancel()) {
            throw new BusinessRuleException("INVALID_STATUS_TRANSITION",
                    "Sale " + sale.saleNumber() + " is already " + sale.status());
        }

        // Check tank existence and capacity before applying reversals.
        Map<Long, BigDecimal> reversalByTank = new LinkedHashMap<>();
        for (SaleItem item : sale.items()) {
            reversalByTank.merge(item.tankId(), item.quantityLitres(), BigDecimal::add);
        }
        for (Map.Entry<Long, BigDecimal> entry : reversalByTank.entrySet()) {
            FuelTank tank = lockedTanks.get(entry.getKey());
            if (tank == null) {
                throw new BusinessRuleException("TANK_NOT_AVAILABLE",
                        "Tank #" + entry.getKey() + " was deleted and cannot receive stock reversal");
            }
            BigDecimal freeSpace = tank.capacityLitres().subtract(tank.currentStockLitres());
            if (entry.getValue().compareTo(freeSpace) > 0) {
                throw new BusinessRuleException("CAPACITY_EXCEEDED",
                        "Reversing " + entry.getValue() + " L exceeds available space ("
                                + freeSpace + " L) in tank " + tank.tankNumber());
            }
        }

        Instant cancelledAt = now();
        sale.cancel(cancelledAt, actor.userId(), request.reason());
        Sale saved = sales.save(sale);

        for (SaleItem item : saved.items()) {
            FuelTank tank = lockedTanks.get(item.tankId());
            tank.applyMovement(item.quantityLitres());
            ledger.append(tank.id(), StockMovementType.SALE_REVERSAL, item.quantityLitres(),
                    tank.currentStockLitres(),
                    "Sale cancellation " + saved.saleNumber() + ": " + saved.cancellationReason(),
                    "SALE", saved.id(), actor.userId(), cancelledAt);
        }
        for (FuelTank tank : lockedTanks.values()) {
            tanks.save(tank);
        }

        auditLogger.record(new AuditEvent("SALE_CANCELLED", "Sale", saved.id(), actor.userId(),
                Map.of("saleNumber", saved.saleNumber(), "totalAmount", saved.totalAmount(),
                        "reason", saved.cancellationReason()), metadata));
        return toResponse(saved);
    }

    @Override
    public DailySalesSummaryResponse dailySummary(LocalDate date) {
        LocalDate effectiveDate = date != null ? date : LocalDate.now(clock);
        return SaleMapper.toDailySummary(sales.summarizeDaily(effectiveDate), categoriesById());
    }

    private Customer resolveOrCreateCustomer(Long customerId, SaleRequests.CustomerInfo info) {
        if (customerId != null) {
            return customers.findByIdForUpdate(customerId).orElseThrow(() -> missingField("customerId"));
        }
        if (info == null) {
            return null;
        }
        String phone = Customer.normalizePhone(info.phone());
        Optional<Customer> existing = customers.findByPhone(phone);
        if (existing.isPresent()) {
            Customer customer = existing.get();
            customer.updateDetails(info.name(), info.email(), info.vehicleNumber());
            return customers.save(customer);
        }
        try {
            return customers.save(new Customer(null, info.name(), phone, info.email(), info.vehicleNumber()));
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE
                    && "customers_phone_key".equals(e.constraint())) {
                throw new TransientDataAccessException("Customer phone created concurrently; retry", e);
            }
            throw e;
        }
    }

    private Shift resolveShift(Long requestedShiftId, Instant saleTime) {
        if (requestedShiftId != null) {
            return shifts.findById(requestedShiftId).orElseThrow(() -> missingField("shiftId"));
        }
        LocalTime localTime = saleTime.atZone(clock.getZone()).toLocalTime();
        List<Shift> allShifts = shifts.findAll();
        for (Shift shift : allShifts) {
            boolean matches = shift.crossesMidnight()
                    ? !localTime.isBefore(shift.startTime()) || localTime.isBefore(shift.endTime())
                    : !localTime.isBefore(shift.startTime()) && localTime.isBefore(shift.endTime());
            if (matches) {
                return shift;
            }
        }
        throw missingField("shiftId");
    }

    private RecordOutcome replayIfMatching(Sale existing, String key, String requestHash) {
        if (!Objects.equals(existing.requestHash(), requestHash)) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REUSE",
                    "Idempotency-Key '" + key + "' was already used with different sale parameters");
        }
        return new RecordOutcome(toResponse(existing), true);
    }

    private <T> T executeWithRetry(Supplier<T> attemptWork) {
        for (int attempt = 1; ; attempt++) {
            try {
                return attemptWork.get();
            } catch (TransientDataAccessException e) {
                if (attempt >= maxTransientRetries) {
                    throw e;
                }
                pauseBeforeRetry(attempt);
            }
        }
    }

    private static void pauseBeforeRetry(int attempt) {
        try {
            Thread.sleep(10L * attempt);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new TransientDataAccessException("Interrupted while retrying transient database failure", ie);
        }
    }

    private SaleResponse toResponse(Sale sale) {
        Customer customer = sale.customerId() == null ? null : customers.findById(sale.customerId()).orElse(null);
        Shift shift = shifts.findById(sale.shiftId()).orElse(null);
        return SaleMapper.toResponse(sale,
                shift == null ? Map.of() : Map.of(shift.id(), shift),
                customer == null ? Map.of() : Map.of(customer.id(), customer),
                nozzlesById(), dispensersById(), tanksById(), categoriesById());
    }

    private static SaleResponse toResponse(Sale sale, Customer customer, Shift shift,
                                           Map<Long, Dispenser> dispenserMap, Map<Long, FuelNozzle> nozzleMap,
                                           Map<Long, FuelTank> tankMap, Map<Long, FuelCategory> categoryMap) {
        return SaleMapper.toResponse(sale,
                shift == null ? Map.of() : Map.of(shift.id(), shift),
                customer == null ? Map.of() : Map.of(customer.id(), customer),
                nozzleMap, dispenserMap, tankMap, categoryMap);
    }

    private static void requireCanView(AuthenticatedUser actor, Sale sale) {
        if (!actor.hasPermission(Permission.SALE_READ_ALL) && sale.createdBy() != actor.userId()) {
            throw new AccessDeniedException("You do not have permission to view another attendant's sale");
        }
    }

    private static void validateDistinctNozzles(List<SaleRequests.Item> items) {
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            if (!seen.add(items.get(i).nozzleId())) {
                throw new ValidationException(List.of(new FieldError("items[" + i + "].nozzleId",
                        "duplicate nozzle in sale", items.get(i).nozzleId())));
            }
        }
    }

    private static String normalizeIdempotencyKey(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException("Header 'Idempotency-Key' must be 1-" + MAX_IDEMPOTENCY_KEY_LENGTH
                    + " non-blank characters when provided");
        }
        return trimmed;
    }

    private static String canonicalHash(AuthenticatedUser actor, SaleRequests.Create request) {
        StringBuilder canonical = new StringBuilder(128);
        canonical.append("user=").append(actor.userId()).append('|')
                .append("custId=").append(request.customerId()).append('|');
        if (request.customer() != null) {
            canonical.append("cust=")
                    .append(request.customer().name() == null ? "" : request.customer().name().strip())
                    .append(',')
                    .append(request.customer().phone() == null ? "" : request.customer().phone().strip())
                    .append(',')
                    .append(request.customer().email() == null ? "" : request.customer().email().strip().toLowerCase())
                    .append(',')
                    .append(request.customer().vehicleNumber() == null ? "" : request.customer().vehicleNumber().strip().toUpperCase())
                    .append('|');
        }
        canonical.append("shift=").append(request.shiftId()).append('|')
                .append("date=").append(request.businessDate()).append('|');
        request.items().stream()
                .sorted(Comparator.comparing(SaleRequests.Item::nozzleId))
                .forEach(i -> canonical.append(i.nozzleId()).append(':')
                        .append(i.quantityLitres().stripTrailingZeros().toPlainString()).append(';'));
        canonical.append('|');
        for (SaleRequests.PaymentInput p : request.payments()) {
            canonical.append(p.method()).append(':')
                    .append(p.amount().stripTrailingZeros().toPlainString()).append(':')
                    .append(p.referenceNumber() == null ? "" : p.referenceNumber().strip()).append(';');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private Map<Long, Dispenser> loadDispensers(Iterable<FuelNozzle> nozzlesToLoad) {
        Map<Long, Dispenser> map = new HashMap<>();
        for (FuelNozzle nozzle : nozzlesToLoad) {
            map.computeIfAbsent(nozzle.dispenserId(), id -> dispensers.findById(id).orElse(null));
        }
        return map;
    }

    private Map<Long, Shift> shiftsById() {
        return shifts.findAll().stream().collect(Collectors.toMap(Shift::id, Function.identity()));
    }

    private Map<Long, FuelCategory> categoriesById() {
        return categories.findAll().stream().collect(Collectors.toMap(FuelCategory::id, Function.identity()));
    }

    private Map<Long, FuelTank> tanksById() {
        return tanks.findAll().stream().collect(Collectors.toMap(FuelTank::id, Function.identity()));
    }

    private Map<Long, FuelNozzle> nozzlesById() {
        return nozzles.findAll().stream().collect(Collectors.toMap(FuelNozzle::id, Function.identity()));
    }

    private Map<Long, Dispenser> dispensersById() {
        return dispensers.findAll().stream().collect(Collectors.toMap(Dispenser::id, Function.identity()));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ValidationException missingField(String field) {
        return new ValidationException(List.of(new FieldError(field, "does not exist", null)));
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("Sale", id);
    }
}
