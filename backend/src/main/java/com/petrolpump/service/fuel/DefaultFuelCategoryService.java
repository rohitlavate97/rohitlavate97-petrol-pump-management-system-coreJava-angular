package com.petrolpump.service.fuel;

import com.petrolpump.dto.fuel.FuelCategoryRequests;
import com.petrolpump.dto.fuel.FuelCategoryResponse;
import com.petrolpump.dto.fuel.FuelPriceChangeResponse;
import com.petrolpump.entity.FuelCategory;
import com.petrolpump.exception.BusinessRuleException;
import com.petrolpump.exception.DataIntegrityViolationException;
import com.petrolpump.exception.DuplicateResourceException;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.exception.ValidationException;
import com.petrolpump.mapper.FuelCategoryMapper;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.repository.fuel.FuelCategoryRepository;
import com.petrolpump.repository.fuel.FuelPriceHistoryRepository;
import com.petrolpump.repository.jdbc.TransactionOperations;
import com.petrolpump.security.AuthenticatedUser;
import com.petrolpump.service.RequestMetadata;
import com.petrolpump.service.audit.AuditEvent;
import com.petrolpump.service.audit.AuditLogger;
import com.petrolpump.validation.FieldError;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Default {@link FuelCategoryService}.
 *
 * <ul>
 *   <li>Writes run in one transaction with their audit row (and history row for prices).</li>
 *   <li>Code/name uniqueness: friendly pre-checks for clear 409s; the unique indexes are the
 *       arbiter when two requests race, and their violations map to the same 409.</li>
 *   <li>Price changes lock the category row first, so the history's "old price" is the price the
 *       change actually replaced - two concurrent changes can't both claim the same predecessor.</li>
 * </ul>
 */
public final class DefaultFuelCategoryService implements FuelCategoryService {

    static final String INITIAL_PRICE_REASON = "Initial price";

    private final FuelCategoryRepository categories;
    private final FuelPriceHistoryRepository history;
    private final TransactionOperations transactions;
    private final AuditLogger auditLogger;
    private final Clock clock;

    public DefaultFuelCategoryService(FuelCategoryRepository categories, FuelPriceHistoryRepository history,
                                      TransactionOperations transactions, AuditLogger auditLogger, Clock clock) {
        this.categories = Objects.requireNonNull(categories, "categories");
        this.history = Objects.requireNonNull(history, "history");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Page<FuelCategoryResponse> list(Boolean active, String term, PageRequest request) {
        return categories.search(active, term, request).map(FuelCategoryMapper::toResponse);
    }

    @Override
    public FuelCategoryResponse get(long id) {
        return FuelCategoryMapper.toResponse(load(id));
    }

    @Override
    public FuelCategoryResponse create(AuthenticatedUser actor, FuelCategoryRequests.Create request, RequestMetadata metadata) {
        FuelCategory category = new FuelCategory(request.code(), request.name(), request.description(), request.pricePerLitre());
        requireUnique(category.code(), category.name(), null);
        return mapUniqueViolations(category, () -> transactions.inTransaction(() -> {
            FuelCategory saved = categories.save(category);
            history.append(saved.id(), null, saved.pricePerLitre(), clock.instant(), actor.userId(), INITIAL_PRICE_REASON);
            auditLogger.record(new AuditEvent("FUEL_CATEGORY_CREATED", "FuelCategory", saved.id(), actor.userId(),
                    Map.of("code", saved.code(), "pricePerLitre", saved.pricePerLitre()), metadata));
            return FuelCategoryMapper.toResponse(saved);
        }));
    }

    @Override
    public FuelCategoryResponse update(AuthenticatedUser actor, long id, FuelCategoryRequests.Update request,
                                       RequestMetadata metadata) {
        return transactions.inTransaction(() -> {
            FuelCategory category = load(id);
            String beforeCode = category.code();
            String beforeName = category.name();
            category.changeDetails(request.code(), request.name(), request.description());
            requireUnique(category.code(), category.name(), id);
            return mapUniqueViolations(category, () -> {
                FuelCategory saved = categories.save(category);
                auditLogger.record(new AuditEvent("FUEL_CATEGORY_UPDATED", "FuelCategory", id, actor.userId(), Map.of(
                        "before", Map.of("code", beforeCode, "name", beforeName),
                        "after", Map.of("code", saved.code(), "name", saved.name())), metadata));
                return FuelCategoryMapper.toResponse(saved);
            });
        });
    }

    @Override
    public FuelCategoryResponse changeStatus(AuthenticatedUser actor, long id, boolean active, RequestMetadata metadata) {
        return transactions.inTransaction(() -> {
            FuelCategory category = load(id);
            if (category.isActive() == active) {
                return FuelCategoryMapper.toResponse(category);
            }
            if (active) {
                category.activate();
            } else {
                category.deactivate();
            }
            FuelCategory saved = categories.save(category);
            auditLogger.record(new AuditEvent(active ? "FUEL_CATEGORY_ACTIVATED" : "FUEL_CATEGORY_DEACTIVATED",
                    "FuelCategory", id, actor.userId(), Map.of(), metadata));
            return FuelCategoryMapper.toResponse(saved);
        });
    }

    @Override
    public FuelCategoryResponse changePrice(AuthenticatedUser actor, long id, FuelCategoryRequests.ChangePrice request,
                                            RequestMetadata metadata) {
        return transactions.inTransaction(() -> {
            FuelCategory category = categories.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResourceNotFoundException("FuelCategory", id));
            BigDecimal newPrice = FuelCategory.normalizePrice(request.pricePerLitre());
            if (newPrice.compareTo(category.pricePerLitre()) == 0) {
                throw new ValidationException(List.of(new FieldError("pricePerLitre", "must differ from the current price", null)));
            }
            BigDecimal oldPrice = category.changePrice(newPrice);
            Instant now = clock.instant();
            FuelCategory saved = categories.save(category);
            history.append(id, oldPrice, saved.pricePerLitre(), now, actor.userId(), request.reason().strip());
            auditLogger.record(new AuditEvent("FUEL_PRICE_CHANGED", "FuelCategory", id, actor.userId(), Map.of(
                    "oldPrice", oldPrice, "newPrice", saved.pricePerLitre(), "reason", request.reason().strip()), metadata));
            return FuelCategoryMapper.toResponse(saved);
        });
    }

    @Override
    public Page<FuelPriceChangeResponse> priceHistory(long id, PageRequest request) {
        load(id);
        return history.findByCategory(id, request).map(FuelCategoryMapper::toResponse);
    }

    @Override
    public void delete(AuthenticatedUser actor, long id, RequestMetadata metadata) {
        transactions.runInTransaction(() -> {
            FuelCategory category = load(id);
            if (categories.isInUse(id)) {
                throw new BusinessRuleException("RESOURCE_IN_USE",
                        "Fuel category " + category.code() + " is used by tanks or sales; deactivate it instead");
            }
            categories.deleteById(id);
            auditLogger.record(new AuditEvent("FUEL_CATEGORY_DELETED", "FuelCategory", id, actor.userId(),
                    Map.of("code", category.code()), metadata));
        });
    }

    private FuelCategory load(long id) {
        return categories.findById(id).orElseThrow(() -> new ResourceNotFoundException("FuelCategory", id));
    }

    private void requireUnique(String code, String name, Long excludingId) {
        if (categories.existsByCode(code, excludingId)) {
            throw new DuplicateResourceException("FuelCategory", "code", code);
        }
        if (categories.existsByName(name, excludingId)) {
            throw new DuplicateResourceException("FuelCategory", "name", name);
        }
    }

    /** A concurrent request may take the code or name between the pre-check and the write. */
    private static <T> T mapUniqueViolations(FuelCategory category, Supplier<T> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException e) {
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE && "fuel_categories_code_key".equals(e.constraint())) {
                throw new DuplicateResourceException("FuelCategory", "code", category.code());
            }
            if (e.kind() == DataIntegrityViolationException.Kind.UNIQUE && "fuel_categories_name_key".equals(e.constraint())) {
                throw new DuplicateResourceException("FuelCategory", "name", category.name());
            }
            throw e;
        }
    }
}
