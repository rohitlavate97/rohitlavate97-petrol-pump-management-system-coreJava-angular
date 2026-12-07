package com.petrolpump.service.reading;

import com.petrolpump.dto.reading.MeterReadingRequests;
import com.petrolpump.dto.reading.MeterReadingResponse;
import com.petrolpump.dto.reading.ShiftResponse;
import com.petrolpump.entity.Dispenser;
import com.petrolpump.entity.FuelNozzle;
import com.petrolpump.entity.FuelTank;
import com.petrolpump.entity.MeterReading;
import com.petrolpump.entity.Shift;
import com.petrolpump.enums.MeterReadingStatus;
import com.petrolpump.exception.BadRequestException;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.mapper.NozzleMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.dispenser.DispenserRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.repository.nozzle.FuelNozzleRepository;
import com.petrolpump.repository.reading.MeterReadingRepository;
import com.petrolpump.repository.reading.ShiftRepository;
import com.petrolpump.repository.sale.SaleRepository;
import com.petrolpump.repository.tank.FuelTankRepository;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.validation.FieldError;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Default {@link MeterReadingService}.
 *
 * <p>The nozzle's totalizer and its readings change together, under the nozzle's row lock (then
 * the reading's, in that order): opening moves the totalizer to the opening value, closing to the
 * closing value. Two attendants opening the same nozzle at once serialize on the lock, and the
 * second sees the first's open reading; the partial unique index backs that up.
 */
public final class DefaultMeterReadingService implements MeterReadingService {

    private final MeterReadingRepository readings;
    private final ShiftRepository shifts;
    private final FuelNozzleRepository nozzles;
    private final DispenserRepository dispensers;
    private final FuelTankRepository tanks;
    private final SaleRepository sales;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultMeterReadingService(MeterReadingRepository readings, ShiftRepository shifts, FuelNozzleRepository nozzles,
                                      DispenserRepository dispensers, FuelTankRepository tanks, TransactionOperations transactions,
                                      AuditLogger auditLogger, Clock clock) {
        this(readings, shifts, nozzles, dispensers, tanks, null, transactions, auditLogger, clock);
    }

    public DefaultMeterReadingService(MeterReadingRepository readings, ShiftRepository shifts, FuelNozzleRepository nozzles,
                                      DispenserRepository dispensers, FuelTankRepository tanks, SaleRepository sales,
                                      TransactionOperations transactions, AuditLogger auditLogger, Clock clock) {
        this.readings = Objects.requireNonNull(readings, "readings");
        this.shifts = Objects.requireNonNull(shifts, "shifts");
        this.nozzles = Objects.requireNonNull(nozzles, "nozzles");
        this.dispensers = Objects.requireNonNull(dispensers, "dispensers");
        this.tanks = Objects.requireNonNull(tanks, "tanks");
        this.sales = sales;
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<ShiftResponse> shifts() {
        return shifts.findAll().stream().map(s -> new ShiftResponse(s.id(), s.name(), s.startTime(), s.endTime(),
                s.crossesMidnight(), s.graceMinutes())).toList();
    }

    @Override
    public MeterReadingResponse open(AuthenticatedUser actor, long nozzleId, MeterReadingRequests.Open request,
                                     RequestMetadata metadata) {
        Shift shift = shifts.findById(request.shiftId())
                .orElseThrow(() -> new ValidationException(List.of(new FieldError("shiftId", "does not exist", null))));
        ZonedDateTime now = ZonedDateTime.now(clock);
        LocalDate day = request.readingDate() != null ? request.readingDate() : shift.businessDateAt(now);
        ZonedDateTime recordable = shift.opensForRecordingAt(day, clock.getZone());
        if (now.isBefore(recordable)) {
            throw new BusinessRuleException("SHIFT_NOT_STARTED", "The " + shift.name() + " shift of " + day
                    + " can be recorded from " + recordable.toLocalDateTime() + " (" + shift.graceMinutes() + " minutes before it starts)");
        }
        BigDecimal opening = FuelNozzle.meterReading(request.openingReading(), "opening reading");
        return transactions.inTransaction(() -> {
            FuelNozzle nozzle = nozzles.findByIdForUpdate(nozzleId)
                    .orElseThrow(() -> new ResourceNotFoundException("FuelNozzle", nozzleId));
            Dispenser dispenser = dispensers.findById(nozzle.dispenserId()).orElseThrow();
            FuelTank tank = tanks.findById(nozzle.tankId()).orElseThrow();
            String label = NozzleMapper.label(dispenser.code(), nozzle.nozzleNumber());
            if (!NozzleMapper.canDispense(nozzle, dispenser, tank)) {
                throw new BusinessRuleException("NOZZLE_NOT_IN_SERVICE", "Nozzle " + label
                        + " can't dispense (check the nozzle, its dispenser and its tank); no shift reading is opened for it");
            }
            Optional<MeterReading> alreadyOpen = readings.findOpenByNozzle(nozzleId);
            if (alreadyOpen.isPresent()) {
                throw readingAlreadyOpen(label, alreadyOpen.get().id());
            }
            if (readings.existsForShift(nozzleId, day, shift.id())) {
                throw duplicateShift(label, shift, day);
            }
            BigDecimal previous = nozzle.currentMeterReading();
            if (opening.compareTo(previous) < 0) {
                throw meterBehind("of nozzle " + label, opening, previous);
            }
            MeterReading reading = new MeterReading(nozzleId, shift.id(), day, previous, opening, actor.userId(), now());
            MeterReading saved;
            try {
                saved = readings.save(reading);
            } catch (DataIntegrityViolationException e) {
                // A concurrent open that slipped past the checks (they run under the nozzle lock, so only
                // a writer bypassing this service could): same answers as the checks.
                if ("nozzle_meter_readings_one_open".equals(e.constraint())) {
                    throw readingAlreadyOpen(label, null);
                }
                if ("nozzle_meter_readings_shift_key".equals(e.constraint())) {
                    throw duplicateShift(label, shift, day);
                }
                throw e;
            }
            nozzle.advanceMeterTo(opening);
            nozzles.updateMeterReading(nozzleId, nozzle.currentMeterReading());
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("nozzle", label);
            details.put("shift", shift.name());
            details.put("readingDate", day.toString());
            details.put("openingReading", saved.openingReading());
            details.put("openingGapLitres", saved.openingGapLitres());
            auditLogger.record(new AuditEvent("METER_READING_OPENED", "MeterReading", saved.id(), actor.userId(), details, metadata));
            return new Views().toResponse(saved);
        });
    }

    @Override
    public MeterReadingResponse close(AuthenticatedUser actor, long readingId, MeterReadingRequests.Close request,
                                      RequestMetadata metadata) {
        long nozzleId = readings.findById(readingId).orElseThrow(() -> notFound(readingId)).nozzleId();
        BigDecimal closing = FuelNozzle.meterReading(request.closingReading(), "closing reading");
        return transactions.inTransaction(() -> {
            FuelNozzle nozzle = lockNozzle(nozzleId);                                        // lock 1: nozzle
            MeterReading reading = readings.findByIdForUpdate(readingId).orElseThrow(() -> notFound(readingId)); // lock 2
            if (reading.status() == MeterReadingStatus.CLOSED) {
                throw new BusinessRuleException("READING_CLOSED", "Meter reading " + readingId + " was closed at "
                        + reading.closingReading() + "; a manager can correct it");
            }
            if (closing.compareTo(reading.openingReading()) < 0) {
                throw closingBelowOpening(closing, reading.openingReading());
            }
            reading.close(closing, actor.userId(), now());
            MeterReading saved = readings.save(reading);
            nozzle.advanceMeterTo(closing);
            nozzles.updateMeterReading(nozzleId, nozzle.currentMeterReading());
            auditLogger.record(new AuditEvent("METER_READING_CLOSED", "MeterReading", readingId, actor.userId(), Map.of(
                    "closingReading", saved.closingReading(), "dispensedLitres", saved.dispensedLitres()), metadata));
            return new Views().toResponse(saved);
        });
    }

    @Override
    public MeterReadingResponse correct(AuthenticatedUser actor, long readingId, MeterReadingRequests.Correct request,
                                        RequestMetadata metadata) {
        long nozzleId = readings.findById(readingId).orElseThrow(() -> notFound(readingId)).nozzleId();
        BigDecimal opening = request.openingReading() == null ? null : FuelNozzle.meterReading(request.openingReading(), "opening reading");
        BigDecimal closing = request.closingReading() == null ? null : FuelNozzle.meterReading(request.closingReading(), "closing reading");
        String reason = request.reason().strip();
        return transactions.inTransaction(() -> {
            FuelNozzle nozzle = lockNozzle(nozzleId);                                        // lock 1: nozzle
            MeterReading reading = readings.findByIdForUpdate(readingId).orElseThrow(() -> notFound(readingId)); // lock 2
            long latest = readings.findLatestByNozzle(nozzleId).orElseThrow().id();
            if (latest != readingId) {
                // A later reading continued from this one's values; changing them would break the chain.
                throw new BusinessRuleException("READING_NOT_LATEST", "Only the nozzle's latest reading (" + latest
                        + ") can be corrected");
            }
            if (closing != null && reading.status() == MeterReadingStatus.OPEN) {
                throw new BusinessRuleException("READING_NOT_CLOSED", "Meter reading " + readingId
                        + " is still open; close it instead of correcting its closing value");
            }
            BigDecimal newOpening = opening == null ? reading.openingReading() : opening;
            BigDecimal newClosing = closing == null ? reading.closingReading() : closing;
            if (newOpening.compareTo(reading.previousReading()) < 0) {
                throw meterBehind("of meter reading " + readingId, newOpening, reading.previousReading());
            }
            if (newClosing != null && newClosing.compareTo(newOpening) < 0) {
                throw closingBelowOpening(newClosing, newOpening);
            }
            Map<String, Object> before = values(reading);
            reading.correct(opening, closing);
            MeterReading saved = readings.save(reading);
            nozzle.correctMeterTo(saved.latestValue());
            nozzles.updateMeterReading(nozzleId, nozzle.currentMeterReading());
            auditLogger.record(new AuditEvent("METER_READING_CORRECTED", "MeterReading", readingId, actor.userId(), Map.of(
                    "before", before, "after", values(saved), "reason", reason), metadata));
            return new Views().toResponse(saved);
        });
    }

    @Override
    public MeterReadingResponse get(long readingId) {
        MeterReading reading = readings.findById(readingId).orElseThrow(() -> notFound(readingId));
        return new Views(List.of(reading)).toResponse(reading);
    }

    @Override
    public Page<MeterReadingResponse> search(Long nozzleId, Long shiftId, LocalDate from, LocalDate to, MeterReadingStatus status,
                                             PageRequest request) {
        requireRange(from, to);
        Page<MeterReading> page = readings.search(nozzleId, shiftId, from, to, status, request);
        Views views = new Views(page.content());
        return page.map(views::toResponse);
    }

    @Override
    public Page<MeterReadingResponse> forNozzle(long nozzleId, LocalDate from, LocalDate to, PageRequest request) {
        if (!nozzles.existsById(nozzleId)) {
            throw new ResourceNotFoundException("FuelNozzle", nozzleId);
        }
        return search(nozzleId, null, from, to, null, request);
    }

    @Override
    public Page<MeterReadingResponse> discrepancies(LocalDate from, LocalDate to, PageRequest request) {
        requireRange(from, to);
        Page<MeterReading> page = sales == null
                ? readings.findWithOpeningGap(from, to, request)
                : readings.findDiscrepancies(from, to, request);
        Views views = new Views(page.content());
        return page.map(views::toResponse);
    }

    private FuelNozzle lockNozzle(long nozzleId) {
        // Deleting a nozzle with an open reading is refused, so a reading's nozzle is live.
        return nozzles.findByIdForUpdate(nozzleId).orElseThrow(() -> new ResourceNotFoundException("FuelNozzle", nozzleId));
    }

    /** Microseconds, as PostgreSQL stores them (see Phase 10C). */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void requireRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("Query parameter 'from' (" + from + ") must not be after 'to' (" + to + ")");
        }
    }

    private static Map<String, Object> values(MeterReading reading) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("openingReading", reading.openingReading());
        if (reading.closingReading() != null) {
            values.put("closingReading", reading.closingReading());
        }
        return values;
    }

    private static BusinessRuleException readingAlreadyOpen(String label, Long openId) {
        return new BusinessRuleException("READING_ALREADY_OPEN", "Nozzle " + label + " already has an open reading"
                + (openId == null ? "" : " (" + openId + ")") + "; close it first");
    }

    private static DuplicateResourceException duplicateShift(String label, Shift shift, LocalDate day) {
        return new DuplicateResourceException("MeterReading", "shift", label + " " + shift.name() + " " + day);
    }

    private static BusinessRuleException meterBehind(String subject, BigDecimal value, BigDecimal last) {
        return new BusinessRuleException("METER_BEHIND", "The opening reading " + value + " " + subject
                + " is behind the meter's last reading " + last + "; a totalizer only counts up");
    }

    private static BusinessRuleException closingBelowOpening(BigDecimal closing, BigDecimal opening) {
        return new BusinessRuleException("CLOSING_BELOW_OPENING", "The closing reading " + closing
                + " is below the opening reading " + opening);
    }

    private static ResourceNotFoundException notFound(long id) {
        return new ResourceNotFoundException("MeterReading", id);
    }

    /** Resolves nozzle labels, shift names and recorded sales once per batch. */
    private final class Views {
        private final Map<Long, String> labelByNozzle = new HashMap<>();
        private final Map<Long, String> codeByDispenser = new HashMap<>();
        private final Map<SaleRepository.NozzleShiftKey, BigDecimal> recordedSales;
        private Map<Long, String> shiftNames;

        Views() {
            this(List.of());
        }

        Views(List<MeterReading> batch) {
            if (sales == null || batch.isEmpty()) {
                this.recordedSales = Map.of();
            } else {
                List<SaleRepository.NozzleShiftKey> keys = batch.stream()
                        .map(r -> new SaleRepository.NozzleShiftKey(r.nozzleId(), r.readingDate(), r.shiftId()))
                        .distinct()
                        .toList();
                this.recordedSales = sales.sumCompletedLitresByNozzleShift(keys);
            }
        }

        MeterReadingResponse toResponse(MeterReading r) {
            if (shiftNames == null) {
                shiftNames = new HashMap<>();
                shifts.findAll().forEach(s -> shiftNames.put(s.id(), s.name()));
            }
            BigDecimal recorded = null;
            BigDecimal variance = null;
            if (sales != null) {
                recorded = recordedSales.getOrDefault(
                        new SaleRepository.NozzleShiftKey(r.nozzleId(), r.readingDate(), r.shiftId()),
                        BigDecimal.ZERO.setScale(FuelNozzle.METER_SCALE, RoundingMode.UNNECESSARY));
                variance = r.dispensedLitres() == null ? null : r.dispensedLitres().subtract(recorded);
            }
            return new MeterReadingResponse(r.id(), r.nozzleId(), labelByNozzle.computeIfAbsent(r.nozzleId(), this::label),
                    r.shiftId(), shiftNames.get(r.shiftId()), r.readingDate(), r.status().name(), r.previousReading(),
                    r.openingReading(), r.closingReading(), r.openingGapLitres(), r.dispensedLitres(),
                    recorded, variance, r.openedBy(), r.openedAt(), r.closedBy(), r.closedAt());
        }

        /** A removed nozzle keeps its history; its label falls back to the id. */
        private String label(long nozzleId) {
            return nozzles.findById(nozzleId)
                    .map(n -> NozzleMapper.label(codeByDispenser.computeIfAbsent(n.dispenserId(),
                            id -> dispensers.findById(id).map(Dispenser::code).orElse("?")), n.nozzleNumber()))
                    .orElse("#" + nozzleId);
        }
    }
}
