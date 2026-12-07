package com.petrolpump.repository;

import com.petrolpump.entity.BaseEntity;
import com.petrolpump.exception.ResourceNotFoundException;
import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;
import com.petrolpump.paging.Sort;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Thread-safe in-memory {@link CrudRepository}: a test fake that behaves like the JDBC
 * repository will, so service tests can use real persistence semantics without a database.
 *
 * <ul>
 *   <li>Ids come from an {@link AtomicLong} (like a database sequence): unique under concurrency.</li>
 *   <li>Entities live in a {@link ConcurrentHashMap}; reads and writes need no external locking.</li>
 *   <li><b>Copies</b> go in and out, as with a database: mutating an entity after
 *       {@code save} or {@code findById} does not change the stored state until it is saved again.</li>
 *   <li>Concurrent updates of the same entity: last write wins (optimistic locking is a
 *       per-table decision in later phases).</li>
 * </ul>
 *
 * @param <T> entity type
 */
public class InMemoryRepository<T extends BaseEntity> implements CrudRepository<T, Long> {

    private final ConcurrentMap<Long, T> store = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final String entityName;
    private final UnaryOperator<T> copier;
    private final Map<String, Comparator<T>> comparators;
    private final Clock clock;

    /**
     * @param entityName  used in "not found" messages
     * @param copier      copy function, typically the entity's copy constructor ({@code Tank::new})
     * @param comparators ascending comparator per sortable property
     * @param clock       source of audit timestamps
     */
    public InMemoryRepository(String entityName, UnaryOperator<T> copier, Map<String, Comparator<T>> comparators, Clock clock) {
        this.entityName = Objects.requireNonNull(entityName, "entityName");
        this.copier = Objects.requireNonNull(copier, "copier");
        this.comparators = Map.copyOf(comparators);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Null-safe ascending comparator for a property (nulls last), for the comparators map. */
    public static <T, U extends Comparable<? super U>> Comparator<T> by(Function<? super T, ? extends U> getter) {
        return Comparator.comparing(getter, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    @Override
    public T save(T entity) {
        Objects.requireNonNull(entity, "entity");
        Instant now = clock.instant();
        if (entity.isNew()) {
            entity.assignId(sequence.incrementAndGet());
            entity.markCreated(now);
            store.put(entity.id(), copier.apply(entity));
            return entity;
        }
        // computeIfPresent is atomic per key: "exists?" and "replace" cannot be interleaved with
        // a concurrent delete of the same id.
        T updated = store.computeIfPresent(entity.id(), (id, current) -> {
            entity.markUpdated(now);
            return copier.apply(entity);
        });
        if (updated == null) {
            throw new ResourceNotFoundException(entityName, entity.id());
        }
        return entity;
    }

    @Override
    public Optional<T> findById(Long id) {
        return Optional.ofNullable(store.get(id)).map(copier);
    }

    @Override
    public List<T> findAll() {
        return store.values().stream().sorted(byId()).map(copier).toList();
    }

    @Override
    public Page<T> findAll(PageRequest request) {
        return page(entity -> true, request);
    }

    /** One page of the entities matching {@code filter}, sorted like {@link #findAll(PageRequest)}. */
    protected Page<T> page(Predicate<T> filter, PageRequest request) {
        // Snapshot first: the map may change while we sort; the page and its total are then
        // computed from one consistent view.
        List<T> snapshot = store.values().stream().filter(filter).toList();
        List<T> content = snapshot.stream()
                .sorted(comparator(request.sort()))
                .skip(request.offset())
                .limit(request.size())
                .map(copier)
                .toList();
        return new Page<>(content, request, snapshot.size());
    }

    @Override
    public boolean existsById(Long id) {
        return store.containsKey(id);
    }

    @Override
    public long count() {
        return store.size();
    }

    @Override
    public boolean deleteById(Long id) {
        return store.remove(id) != null;
    }

    private Comparator<T> comparator(Sort sort) {
        Comparator<T> result = null;
        for (Sort.Order order : sort.orders()) {
            Comparator<T> property = comparators.get(order.property());
            if (property == null) {
                throw new IllegalArgumentException("No comparator for sort property '" + order.property() + "'");
            }
            if (order.direction() == Sort.Direction.DESC) {
                property = property.reversed();
            }
            result = result == null ? property : result.thenComparing(property);
        }
        // Tie-break on id: equal sort keys must keep a stable order, or items would jump
        // between pages.
        return result == null ? byId() : result.thenComparing(byId());
    }

    private Comparator<T> byId() {
        return Comparator.comparing((T entity) -> entity.id());
    }
}
