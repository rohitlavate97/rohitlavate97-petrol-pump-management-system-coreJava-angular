package com.petrolpump.repository;

import com.petrolpump.paging.Page;
import com.petrolpump.paging.PageRequest;

import java.util.List;
import java.util.Optional;

/**
 * Generic persistence contract shared by every aggregate's repository.
 *
 * <p>Two type parameters: {@code T}, the entity type, and {@code ID}, its key type. Most
 * entities use {@code Long} ids ({@code CrudRepository<FuelTank, Long>}); keeping {@code ID}
 * generic lets the same contract describe tables with other keys. Feature repositories extend
 * this interface with their own queries ({@code findByCode}, {@code findLowStock}...).
 *
 * <p>Implementations: JDBC in production (Phase 6B), an in-memory fake in tests.
 *
 * @param <T>  entity type
 * @param <ID> identifier type
 */
public interface CrudRepository<T, ID> {

    /**
     * Inserts a new entity (assigning its id and creation time) or updates an existing one
     * (refreshing its update time).
     *
     * @return the same entity, now with id and timestamps
     * @throws com.petrolpump.exception.ResourceNotFoundException when updating an entity that
     *         no longer exists
     */
    T save(T entity);

    Optional<T> findById(ID id);

    /** All entities ordered by id. Only for small reference tables; use paging otherwise. */
    List<T> findAll();

    /** One page, ordered by the request's sort, with a stable tie-break on id. */
    Page<T> findAll(PageRequest request);

    boolean existsById(ID id);

    long count();

    /** @return {@code true} if an entity was deleted, {@code false} if none had that id */
    boolean deleteById(ID id);
}
