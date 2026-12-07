package com.petrolpump.paging;

import java.util.Objects;

/**
 * Which page of a result to load.
 *
 * @param page zero-based page index
 * @param size items per page, {@code 1..MAX_SIZE}
 * @param sort sort orders, already checked against the resource's {@link SortFields}
 */
public record PageRequest(int page, int size, Sort sort) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public PageRequest {
        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0 but was " + page);
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_SIZE + " but was " + size);
        }
        Objects.requireNonNull(sort, "sort");
    }

    public static PageRequest of(int page, int size) {
        return new PageRequest(page, size, Sort.unsorted());
    }

    /**
     * Row offset for SQL {@code OFFSET}. Computed in {@code long}: {@code page * size} in
     * {@code int} would overflow for a large page index and silently become negative.
     */
    public long offset() {
        return (long) page * size;
    }

    public PageRequest withSort(Sort newSort) {
        return new PageRequest(page, size, newSort);
    }
}
