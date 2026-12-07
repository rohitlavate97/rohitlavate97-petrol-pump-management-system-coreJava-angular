package com.petrolpump.repository.purchasing;

import com.petrolpump.entity.Supplier;
import com.petrolpump.enums.SupplierStatus;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.InMemoryRepository;

import java.time.Clock;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongPredicate;

/** Test fake enforcing the schema's partial unique indexes on code and GSTIN among live suppliers. */
public class InMemorySupplierRepository extends InMemoryRepository<Supplier> implements SupplierRepository {

    private final Map<Long, Supplier> allEverStored = new HashMap<>();
    private LongPredicate inUse = id -> false;

    public InMemorySupplierRepository(Clock clock) {
        super("Supplier", Supplier::new, Map.of(
                "code", InMemoryRepository.by(Supplier::code),
                "name", InMemoryRepository.by(Supplier::name),
                "createdAt", InMemoryRepository.by(Supplier::createdAt),
                "id", Comparator.comparingLong(Supplier::id)), clock);
    }

    @Override
    public synchronized Supplier save(Supplier supplier) {
        Long self = supplier.isNew() ? null : supplier.id();
        if (codeTaken(supplier.code(), self)) {
            throw violation("suppliers_code_key");
        }
        if (gstinTaken(supplier.gstin(), self)) {
            throw violation("suppliers_gstin_key");
        }
        Supplier saved = super.save(supplier);
        allEverStored.put(saved.id(), new Supplier(saved));
        return saved;
    }

    private boolean codeTaken(String code, Long excludingId) {
        String normalized = Supplier.normalizeCode(code);
        return findAll().stream().anyMatch(s -> s.code().equals(normalized) && !s.id().equals(excludingId));
    }

    private boolean gstinTaken(String gstin, Long excludingId) {
        String normalized = Supplier.normalizeGstin(gstin);
        return normalized != null
                && findAll().stream().anyMatch(s -> normalized.equals(s.gstin()) && !s.id().equals(excludingId));
    }

    private static DataIntegrityViolationException violation(String constraint) {
        return new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE, constraint,
                "duplicate key value violates unique constraint \"" + constraint + "\"", null);
    }

    @Override
    public Optional<Supplier> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public synchronized Map<Long, Supplier> findByIdsIncludingDeleted(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Supplier> result = new HashMap<>();
        for (Long id : ids) {
            Supplier s = allEverStored.get(id);
            if (s != null) {
                result.put(id, new Supplier(s));
            }
        }
        return result;
    }

    @Override
    public Page<Supplier> search(SupplierStatus status, String term, PageRequest request) {
        String needle = term == null || term.isBlank() ? null : term.strip().toLowerCase(Locale.ROOT);
        return page(s -> (status == null || s.status() == status)
                && (needle == null || s.code().toLowerCase(Locale.ROOT).contains(needle)
                    || s.name().toLowerCase(Locale.ROOT).contains(needle)
                    || (s.gstin() != null && s.gstin().toLowerCase(Locale.ROOT).contains(needle))), request);
    }

    @Override
    public boolean existsByCode(String code, Long excludingId) {
        return codeTaken(code, excludingId);
    }

    @Override
    public boolean existsByGstin(String gstin, Long excludingId) {
        return gstinTaken(gstin, excludingId);
    }

    @Override
    public boolean isInUse(long id) {
        return inUse.test(id);
    }

    public InMemorySupplierRepository inUseWhen(LongPredicate check) {
        this.inUse = Objects.requireNonNull(check, "check");
        return this;
    }
}
