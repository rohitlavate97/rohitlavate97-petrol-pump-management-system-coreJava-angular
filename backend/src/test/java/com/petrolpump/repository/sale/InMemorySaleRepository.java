package com.petrolpump.repository.sale;

import com.petrolpump.entity.Customer;
import com.petrolpump.entity.Payment;
import com.petrolpump.entity.Sale;
import com.petrolpump.entity.SaleItem;
import com.petrolpump.entity.SaleRestorer;
import com.petrolpump.enums.PaymentMethod;
import com.petrolpump.enums.SaleStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/** Test fake enforcing unique {@code saleNumber} and {@code idempotencyKey} and computing summaries. */
public class InMemorySaleRepository implements SaleRepository {

    private final List<Sale> rows = new ArrayList<>();
    private final AtomicLong saleSeq = new AtomicLong();
    private final AtomicLong idSeq = new AtomicLong();
    private final AtomicLong itemIdSeq = new AtomicLong();
    private final AtomicLong paymentIdSeq = new AtomicLong();
    private final Clock clock;
    private CustomerRepository customers;

    public InMemorySaleRepository(Clock clock) {
        this.clock = clock;
    }

    public InMemorySaleRepository withCustomers(CustomerRepository customers) {
        this.customers = customers;
        return this;
    }

    @Override
    public String nextSaleNumber(LocalDate businessDate) {
        return String.format("SALE-%d-%06d", businessDate.getYear(), saleSeq.incrementAndGet());
    }

    @Override
    public synchronized Sale save(Sale sale) {
        Long self = sale.isNew() ? null : sale.id();
        String normalizedNumber = Sale.normalizeSaleNumber(sale.saleNumber());
        if (rows.stream().anyMatch(s -> s.saleNumber().equals(normalizedNumber) && !s.id().equals(self))) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE,
                    "sales_sale_number_key", "duplicate key value violates unique constraint \"sales_sale_number_key\"", null);
        }
        if (sale.idempotencyKey() != null && rows.stream().anyMatch(
                s -> sale.idempotencyKey().equals(s.idempotencyKey()) && !s.id().equals(self))) {
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE,
                    "sales_idempotency_key", "duplicate key value violates unique constraint \"sales_idempotency_key\"", null);
        }
        if (sale.isNew()) {
            sale.assignId(idSeq.incrementAndGet());
            sale.markCreated(clock.instant());
        } else {
            if (!rows.removeIf(s -> s.id().equals(self))) {
                throw new ResourceNotFoundException("Sale", self);
            }
            sale.markUpdated(clock.instant());
        }
        List<SaleItem> persistedItems = sale.items().stream()
                .map(i -> i.id() != null ? i : new SaleItem(itemIdSeq.incrementAndGet(), i.lineNumber(),
                        i.nozzleId(), i.tankId(), i.fuelCategoryId(), i.quantityLitres(), i.unitPrice(), i.lineAmount()))
                .toList();
        List<Payment> persistedPayments = sale.payments().stream()
                .map(p -> p.id() != null ? p : new Payment(paymentIdSeq.incrementAndGet(), p.lineNumber(),
                        p.method(), p.amount(), p.referenceNumber(), p.paidAt()))
                .toList();
        Sale stored = SaleRestorer.restore(sale.id(), sale.saleNumber(), sale.idempotencyKey(), sale.requestHash(),
                sale.saleTime(), sale.businessDate(), sale.customerId(), sale.attendantEmployeeId(), sale.shiftId(),
                sale.status(), sale.cancelledAt(), sale.cancelledBy(), sale.cancellationReason(), sale.createdBy(),
                sale.createdAt(), sale.updatedAt(), persistedItems, persistedPayments);
        rows.add(stored);
        return new Sale(stored);
    }

    @Override
    public synchronized Optional<Sale> findById(long id) {
        return rows.stream().filter(s -> s.id() == id).findFirst().map(Sale::new);
    }

    @Override
    public Optional<Sale> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public synchronized Optional<Sale> findByIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        String key = idempotencyKey.strip();
        return rows.stream().filter(s -> key.equals(s.idempotencyKey())).findFirst().map(Sale::new);
    }

    @Override
    public synchronized Page<Sale> search(Long createdBy, Long customerId, Long shiftId, Long fuelCategoryId,
                                          SaleStatus status, LocalDate from, LocalDate to, String term,
                                          PageRequest request) {
        String upperNeedle = term == null || term.isBlank() ? null : term.strip().toUpperCase(Locale.ROOT);
        String lowerNeedle = term == null || term.isBlank() ? null : term.strip().toLowerCase(Locale.ROOT);
        return page(s -> (createdBy == null || s.createdBy() == createdBy)
                && (customerId == null || customerId.equals(s.customerId()))
                && (shiftId == null || s.shiftId() == shiftId)
                && (fuelCategoryId == null || s.items().stream().anyMatch(i -> i.fuelCategoryId() == fuelCategoryId))
                && (status == null || s.status() == status)
                && (from == null || !s.businessDate().isBefore(from))
                && (to == null || !s.businessDate().isAfter(to))
                && (upperNeedle == null || matchesTerm(s, upperNeedle, lowerNeedle)), request);
    }

    private boolean matchesTerm(Sale sale, String upperNeedle, String lowerNeedle) {
        if (sale.saleNumber().contains(upperNeedle)) {
            return true;
        }
        if (customers == null || sale.customerId() == null) {
            return false;
        }
        Optional<Customer> customer = customers.findById(sale.customerId());
        return customer.filter(c -> c.phone().contains(lowerNeedle)
                || c.name().toLowerCase(Locale.ROOT).contains(lowerNeedle)
                || (c.vehicleNumber() != null && c.vehicleNumber().contains(upperNeedle))).isPresent();
    }

    @Override
    public synchronized DailySummary summarizeDaily(LocalDate businessDate) {
        List<Sale> daySales = rows.stream().filter(s -> s.businessDate().equals(businessDate)).toList();
        long completedCount = daySales.stream().filter(s -> s.status() == SaleStatus.COMPLETED).count();
        long cancelledCount = daySales.stream().filter(s -> s.status() == SaleStatus.CANCELLED).count();
        List<Sale> completed = daySales.stream().filter(s -> s.status() == SaleStatus.COMPLETED).toList();

        BigDecimal totalAmount = completed.stream().map(Sale::totalAmount)
                .reduce(BigDecimal.ZERO.setScale(SaleItem.MONEY_SCALE, RoundingMode.UNNECESSARY), BigDecimal::add);

        Map<Long, BigDecimal> litresByFuel = new LinkedHashMap<>();
        Map<Long, BigDecimal> amountByFuel = new LinkedHashMap<>();
        completed.stream().flatMap(s -> s.items().stream()).forEach(item -> {
            litresByFuel.merge(item.fuelCategoryId(), item.quantityLitres(), BigDecimal::add);
            amountByFuel.merge(item.fuelCategoryId(), item.lineAmount(), BigDecimal::add);
        });
        List<FuelTotal> byFuel = litresByFuel.keySet().stream().sorted()
                .map(id -> new FuelTotal(id,
                        litresByFuel.get(id).setScale(SaleItem.QUANTITY_SCALE, RoundingMode.UNNECESSARY),
                        amountByFuel.get(id).setScale(SaleItem.MONEY_SCALE, RoundingMode.UNNECESSARY)))
                .toList();
        BigDecimal totalLitres = byFuel.stream().map(FuelTotal::litres)
                .reduce(BigDecimal.ZERO.setScale(SaleItem.QUANTITY_SCALE, RoundingMode.UNNECESSARY), BigDecimal::add);

        Map<PaymentMethod, Long> countByMethod = new LinkedHashMap<>();
        Map<PaymentMethod, BigDecimal> amountByMethod = new LinkedHashMap<>();
        completed.stream().flatMap(s -> s.payments().stream()).forEach(payment -> {
            countByMethod.merge(payment.method(), 1L, Long::sum);
            amountByMethod.merge(payment.method(), payment.amount(), BigDecimal::add);
        });
        List<PaymentTotal> byPaymentMethod = countByMethod.keySet().stream()
                .sorted(Comparator.comparing(Enum::name))
                .map(method -> new PaymentTotal(method, countByMethod.get(method),
                        amountByMethod.get(method).setScale(SaleItem.MONEY_SCALE, RoundingMode.UNNECESSARY)))
                .toList();

        return new DailySummary(businessDate, completedCount, cancelledCount, totalLitres, totalAmount,
                byFuel, byPaymentMethod);
    }

    @Override
    public synchronized Map<NozzleShiftKey, BigDecimal> sumCompletedLitresByNozzleShift(Collection<NozzleShiftKey> keys) {
        if (keys == null || keys.isEmpty()) {
            return Map.of();
        }
        Map<NozzleShiftKey, BigDecimal> result = new LinkedHashMap<>();
        rows.stream().filter(s -> s.status() == SaleStatus.COMPLETED).forEach(sale -> {
            for (SaleItem item : sale.items()) {
                NozzleShiftKey key = new NozzleShiftKey(item.nozzleId(), sale.businessDate(), sale.shiftId());
                if (keys.contains(key)) {
                    result.merge(key, item.quantityLitres(), BigDecimal::add);
                }
            }
        });
        return result;
    }

    @Override
    public synchronized boolean existsItemForFuelCategory(long fuelCategoryId) {
        return rows.stream().flatMap(s -> s.items().stream()).anyMatch(i -> i.fuelCategoryId() == fuelCategoryId);
    }

    private Page<Sale> page(Predicate<Sale> filter, PageRequest request) {
        Map<String, Comparator<Sale>> comparators = new HashMap<>();
        comparators.put("saleTime", Comparator.comparing(Sale::saleTime));
        comparators.put("saleNumber", Comparator.comparing(Sale::saleNumber));
        comparators.put("totalAmount", Comparator.comparing(Sale::totalAmount));
        comparators.put("createdAt", Comparator.comparing(Sale::createdAt));
        comparators.put("id", Comparator.comparingLong(Sale::id));
        Comparator<Sale> sort = null;
        for (Sort.Order order : request.sort().orders()) {
            Comparator<Sale> comp = comparators.get(order.property());
            if (order.direction() == Sort.Direction.DESC) {
                comp = comp.reversed();
            }
            sort = sort == null ? comp : sort.thenComparing(comp);
        }
        Comparator<Sale> tieBreak = Comparator.comparingLong(Sale::id);
        Comparator<Sale> effective = sort == null ? tieBreak : sort.thenComparing(tieBreak);
        List<Sale> matching = rows.stream().filter(filter).sorted(effective).map(Sale::new).toList();
        return new Page<>(matching.stream().skip(request.offset()).limit(request.size()).toList(), request, matching.size());
    }
}
