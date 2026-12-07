package com.petrolpump.paging;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * One page of results, as returned by a repository or service.
 *
 * @param content       the items on this page
 * @param request       the request that produced it
 * @param totalElements number of matching items across all pages
 * @param <T>           item type
 */
public record Page<T>(List<T> content, PageRequest request, long totalElements) {

    public Page {
        content = List.copyOf(content);
        Objects.requireNonNull(request, "request");
        if (totalElements < 0) {
            throw new IllegalArgumentException("totalElements must be >= 0");
        }
        if (content.size() > request.size()) {
            throw new IllegalArgumentException("page content exceeds the requested size");
        }
    }

    public int totalPages() {
        return Math.toIntExact(Math.ceilDiv(totalElements, (long) request.size()));
    }

    public boolean hasNext() {
        return request.page() + 1 < totalPages();
    }

    /** Converts items, e.g. entities to DTOs, keeping paging information (PECS wildcards). */
    public <R> Page<R> map(Function<? super T, ? extends R> mapper) {
        Objects.requireNonNull(mapper, "mapper");
        List<R> mapped = content.stream().<R>map(mapper).toList();
        return new Page<>(mapped, request, totalElements);
    }
}
