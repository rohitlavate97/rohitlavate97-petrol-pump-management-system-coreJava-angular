package com.petrolpump.repository.dispenser;

import com.petrolpump.entity.Dispenser;
import com.petrolpump.enums.DispenserStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.InMemoryRepository;

import java.time.Clock;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongPredicate;

/** Test fake with the schema's two partial unique indexes (code; serial number when present). */
public class InMemoryDispenserRepository extends InMemoryRepository<Dispenser> implements DispenserRepository {

    private LongPredicate inUse = id -> false;

    public InMemoryDispenserRepository(Clock clock) {
        super("Dispenser", Dispenser::new, Map.of(
                "code", InMemoryRepository.by(Dispenser::code),
                "name", InMemoryRepository.by(Dispenser::name),
                // Like PostgreSQL: NULLs last ascending, first descending (the comparator is reversed for DESC).
                "installedOn", Comparator.comparing(Dispenser::installedOn, Comparator.nullsLast(Comparator.naturalOrder())),
                "createdAt", InMemoryRepository.by(Dispenser::createdAt)), clock);
    }

    @Override
    public Dispenser save(Dispenser dispenser) {
        // The "indexes" use private checks, so a test overriding the exists... methods (to simulate a
        // race past the service's pre-check) still hits them, like the real unique indexes.
        Long self = dispenser.isNew() ? null : dispenser.id();
        if (codeTaken(dispenser.code(), self)) {
            throw violation("dispensers_code_key");
        }
        if (serialTaken(dispenser.serialNumber(), self)) {
            throw violation("dispensers_serial_number_key");
        }
        return super.save(dispenser);
    }

    private boolean codeTaken(String code, Long excludingId) {
        String normalized = Dispenser.normalizeCode(code);
        return findAll().stream().anyMatch(d -> d.code().equals(normalized) && !d.id().equals(excludingId));
    }

    private boolean serialTaken(String serialNumber, Long excludingId) {
        String normalized = Dispenser.normalizeSerialNumber(serialNumber);
        return normalized != null
                && findAll().stream().anyMatch(d -> normalized.equals(d.serialNumber()) && !d.id().equals(excludingId));
    }

    private static DataIntegrityViolationException violation(String constraint) {
        return new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE, constraint,
                "duplicate key value violates unique constraint \"" + constraint + "\"", null);
    }

    @Override
    public Optional<Dispenser> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public Page<Dispenser> search(DispenserStatus status, String term, PageRequest request) {
        String needle = term == null || term.isBlank() ? null : term.strip().toLowerCase(Locale.ROOT);
        return page(d -> (status == null || d.status() == status)
                && (needle == null || d.code().toLowerCase(Locale.ROOT).contains(needle)
                    || d.name().toLowerCase(Locale.ROOT).contains(needle)), request);
    }

    @Override
    public boolean existsByCode(String code, Long excludingId) {
        return codeTaken(code, excludingId);
    }

    @Override
    public boolean existsBySerialNumber(String serialNumber, Long excludingId) {
        return serialTaken(serialNumber, excludingId);
    }

    @Override
    public boolean isInUse(long id) {
        return inUse.test(id);
    }

    /** Stands in for the nozzle query, e.g. {@code id -> nozzles.findAll().stream().anyMatch(...)}. */
    public InMemoryDispenserRepository inUseWhen(LongPredicate check) {
        this.inUse = Objects.requireNonNull(check, "check");
        return this;
    }
}
