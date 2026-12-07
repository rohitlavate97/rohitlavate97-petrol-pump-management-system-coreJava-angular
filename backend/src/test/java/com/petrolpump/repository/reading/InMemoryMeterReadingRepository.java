package com.petrolpump.repository.reading;

import com.petrolpump.entity.MeterReading;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;
import com.petrolpump.repository.sale.SaleRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Test fake with the schema's two uniqueness rules (one row per nozzle, day and shift; one open
 * reading per nozzle). Sorts by the default order, or by the first requested field's direction.
 */
public class InMemoryMeterReadingRepository implements MeterReadingRepository {

    private final List<MeterReading> rows = new ArrayList<>();
    private final Clock clock;
    private long nextId = 1;
    private SaleRepository sales;

    public InMemoryMeterReadingRepository(Clock clock) {
        this.clock = clock;
    }

    public InMemoryMeterReadingRepository withSales(SaleRepository sales) {
        this.sales = Objects.requireNonNull(sales, "sales");
        return this;
    }

    @Override
    public synchronized MeterReading save(MeterReading reading) {
        Long self = reading.isNew() ? null : reading.id();
        if (rows.stream().anyMatch(r -> !r.id().equals(self) && r.nozzleId() == reading.nozzleId()
                && r.readingDate().equals(reading.readingDate()) && r.shiftId() == reading.shiftId())) {
            throw violation("nozzle_meter_readings_shift_key");
        }
        if (reading.status() == MeterReadingStatus.OPEN && rows.stream().anyMatch(r -> !r.id().equals(self)
                && r.nozzleId() == reading.nozzleId() && r.status() == MeterReadingStatus.OPEN)) {
            throw violation("nozzle_meter_readings_one_open");
        }
        if (reading.isNew()) {
            reading.markCreated(clock.instant());
            reading.assignId(nextId++);
        } else {
            if (!rows.removeIf(r -> r.id().equals(self))) {
                throw new ResourceNotFoundException("MeterReading", self);
            }
            reading.markUpdated(clock.instant());
        }
        rows.add(new MeterReading(reading));
        return reading;
    }

    private static DataIntegrityViolationException violation(String constraint) {
        return new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE, constraint,
                "duplicate key value violates unique constraint \"" + constraint + "\"", null);
    }

    @Override
    public synchronized Optional<MeterReading> findById(long id) {
        return rows.stream().filter(r -> r.id() == id).findFirst().map(MeterReading::new);
    }

    @Override
    public Optional<MeterReading> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public synchronized Optional<MeterReading> findOpenByNozzle(long nozzleId) {
        return rows.stream().filter(r -> r.nozzleId() == nozzleId && r.status() == MeterReadingStatus.OPEN).findFirst()
                .map(MeterReading::new);
    }

    @Override
    public synchronized Optional<MeterReading> findLatestByNozzle(long nozzleId) {
        return rows.stream().filter(r -> r.nozzleId() == nozzleId)
                .max(Comparator.comparing(MeterReading::openedAt).thenComparing(MeterReading::id)).map(MeterReading::new);
    }

    @Override
    public synchronized boolean existsForShift(long nozzleId, LocalDate readingDate, long shiftId) {
        return rows.stream().anyMatch(r -> r.nozzleId() == nozzleId && r.readingDate().equals(readingDate) && r.shiftId() == shiftId);
    }

    @Override
    public Page<MeterReading> search(Long nozzleId, Long shiftId, LocalDate from, LocalDate to, MeterReadingStatus status,
                                     PageRequest request) {
        return page(r -> (nozzleId == null || r.nozzleId() == nozzleId)
                && (shiftId == null || r.shiftId() == shiftId)
                && inRange(r, from, to)
                && (status == null || r.status() == status), request);
    }

    @Override
    public Page<MeterReading> findWithOpeningGap(LocalDate from, LocalDate to, PageRequest request) {
        return page(r -> r.openingGapLitres().signum() != 0 && inRange(r, from, to), request);
    }

    @Override
    public synchronized Page<MeterReading> findDiscrepancies(LocalDate from, LocalDate to, PageRequest request) {
        if (sales == null) {
            return findWithOpeningGap(from, to, request);
        }
        List<SaleRepository.NozzleShiftKey> closedKeys = rows.stream()
                .filter(r -> r.status() == MeterReadingStatus.CLOSED && inRange(r, from, to))
                .map(r -> new SaleRepository.NozzleShiftKey(r.nozzleId(), r.readingDate(), r.shiftId()))
                .distinct()
                .toList();
        Map<SaleRepository.NozzleShiftKey, BigDecimal> recorded = sales.sumCompletedLitresByNozzleShift(closedKeys);
        return page(r -> inRange(r, from, to) && (r.openingGapLitres().signum() != 0
                || (r.dispensedLitres() != null && r.dispensedLitres().compareTo(recorded.getOrDefault(
                        new SaleRepository.NozzleShiftKey(r.nozzleId(), r.readingDate(), r.shiftId()),
                        BigDecimal.ZERO)) != 0)),
                request);
    }

    private static boolean inRange(MeterReading r, LocalDate from, LocalDate to) {
        return (from == null || !r.readingDate().isBefore(from)) && (to == null || !r.readingDate().isAfter(to));
    }

    private synchronized Page<MeterReading> page(Predicate<MeterReading> filter, PageRequest request) {
        Comparator<MeterReading> newestFirst = Comparator.comparing(MeterReading::readingDate)
                .thenComparing(MeterReading::openedAt).thenComparing(MeterReading::id).reversed();
        boolean ascending = !request.sort().orders().isEmpty() && request.sort().orders().get(0).direction() == Sort.Direction.ASC;
        List<MeterReading> matching = rows.stream().filter(filter).sorted(ascending ? newestFirst.reversed() : newestFirst)
                .map(MeterReading::new).toList();
        return new Page<>(matching.stream().skip(request.offset()).limit(request.size()).toList(), request, matching.size());
    }

    public synchronized List<MeterReading> all() {
        return rows.stream().map(MeterReading::new).toList();
    }
}
