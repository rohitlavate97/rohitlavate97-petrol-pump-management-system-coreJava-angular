package com.petrolpump.entity;

import java.time.Instant;
import java.util.Objects;

/**
 * Common state of every persistent entity: a database-generated id and audit timestamps.
 *
 * <p>An <b>abstract class</b>, not an interface, because it carries <em>state</em> (fields)
 * and enforces invariants on it; interfaces can only declare behaviour.
 *
 * <h2>Identity and equality</h2>
 * Entities are equal when they are of the same class and have the same <em>assigned</em> id.
 * Two new (unsaved) entities are never equal, unless they are the same object.
 * {@code hashCode} is constant per class rather than derived from the id: the id changes from
 * {@code null} to a value when the entity is saved, and a hash that changed after insertion into
 * a {@code HashSet} would make the entity unfindable in that set. A constant hash keeps the
 * equals/hashCode contract across that transition, at the cost of hash buckets per class - fine
 * for the small collections entities live in. Both methods are {@code final} so subclasses
 * can't break the contract; {@code getClass()} (not {@code instanceof}) keeps equality symmetric
 * between a class and its subclasses.
 *
 * <p>Entities are mutable domain objects with identity over time; DTOs (records) are immutable
 * snapshots for the API. Entities are not thread-safe: share them across threads only through a
 * repository, which hands out copies.
 */
public abstract class BaseEntity {

    private Long id;
    private Instant createdAt;
    private Instant updatedAt;

    /** For new, unsaved entities. */
    protected BaseEntity() {
    }

    /** Copy constructor for subclasses: repositories store and hand out copies. */
    protected BaseEntity(BaseEntity source) {
        Objects.requireNonNull(source, "source");
        this.id = source.id;
        this.createdAt = source.createdAt;
        this.updatedAt = source.updatedAt;
    }

    public Long id() {
        return id;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public boolean isNew() {
        return id == null;
    }

    /**
     * Sets the generated id. Called once by the repository on insert.
     *
     * @throws IllegalStateException    if an id is already assigned (ids never change)
     * @throws IllegalArgumentException if the id is not positive
     */
    public void assignId(long newId) {
        if (id != null) {
            throw new IllegalStateException(getClass().getSimpleName() + " already has id " + id);
        }
        if (newId <= 0) {
            throw new IllegalArgumentException("id must be positive but was " + newId);
        }
        this.id = newId;
    }

    /** Sets both timestamps on insert. */
    public void markCreated(Instant at) {
        Objects.requireNonNull(at, "at");
        this.createdAt = at;
        this.updatedAt = at;
    }

    /**
     * @throws IllegalStateException    if the entity was never created
     * @throws IllegalArgumentException if {@code at} is before the creation time
     */
    public void markUpdated(Instant at) {
        Objects.requireNonNull(at, "at");
        if (createdAt == null) {
            throw new IllegalStateException("Cannot update an entity that was never created");
        }
        if (at.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not be before createdAt");
        }
        this.updatedAt = at;
    }

    @Override
    public final boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || getClass() != other.getClass()) {
            return false;
        }
        BaseEntity entity = (BaseEntity) other;
        return id != null && id.equals(entity.id);
    }

    @Override
    public final int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "#" + (id == null ? "new" : id);
    }
}
