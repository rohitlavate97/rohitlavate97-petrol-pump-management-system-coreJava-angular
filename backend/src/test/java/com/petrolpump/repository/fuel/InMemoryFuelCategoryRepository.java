package com.petrolpump.repository.fuel;

import com.petrolpump.entity.FuelCategory;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.InMemoryRepository;

import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongPredicate;

/** Test fake with the database's uniqueness rules (code; name ignoring case) and the same constraint names. */
public class InMemoryFuelCategoryRepository extends InMemoryRepository<FuelCategory> implements FuelCategoryRepository {

    private LongPredicate inUse = id -> false;

    public InMemoryFuelCategoryRepository(Clock clock) {
        super("FuelCategory", FuelCategory::new, Map.of(
                "code", InMemoryRepository.by(FuelCategory::code),
                "name", InMemoryRepository.by(FuelCategory::name),
                "pricePerLitre", InMemoryRepository.by(FuelCategory::pricePerLitre),
                "createdAt", InMemoryRepository.by(FuelCategory::createdAt)), clock);
    }

    public InMemoryFuelCategoryRepository inUseWhen(LongPredicate inUse) {
        this.inUse = Objects.requireNonNull(inUse, "inUse");
        return this;
    }

    @Override
    public FuelCategory save(FuelCategory category) {
        Long self = category.isNew() ? null : category.id();
        if (existsByCode(category.code(), self) || existsByName(category.name(), self)) {
            String constraint = existsByCode(category.code(), self) ? "fuel_categories_code_key" : "fuel_categories_name_key";
            throw new DataIntegrityViolationException(DataIntegrityViolationException.Kind.UNIQUE, constraint,
                    "duplicate key value violates unique constraint \"" + constraint + "\"", null);
        }
        return super.save(category);
    }

    @Override
    public Optional<FuelCategory> findByIdForUpdate(long id) {
        return findById(id);
    }

    @Override
    public Page<FuelCategory> search(Boolean active, String term, PageRequest request) {
        String needle = term == null || term.isBlank() ? null : term.strip().toLowerCase(Locale.ROOT);
        return page(category -> (active == null || category.isActive() == active)
                && (needle == null || category.code().toLowerCase(Locale.ROOT).contains(needle)
                    || category.name().toLowerCase(Locale.ROOT).contains(needle)), request);
    }

    @Override
    public boolean existsByCode(String code, Long excludingId) {
        String normalized = FuelCategory.normalizeCode(code);
        return findAll().stream().anyMatch(c -> c.code().equals(normalized) && !c.id().equals(excludingId));
    }

    @Override
    public boolean existsByName(String name, Long excludingId) {
        return findAll().stream().anyMatch(c -> c.name().equalsIgnoreCase(name.strip()) && !c.id().equals(excludingId));
    }

    @Override
    public boolean isInUse(long id) {
        return inUse.test(id);
    }
}
