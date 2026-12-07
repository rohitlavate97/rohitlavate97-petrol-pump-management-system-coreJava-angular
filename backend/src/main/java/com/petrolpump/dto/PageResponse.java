package com.petrolpump.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.petrolpump.paging.Page;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * One page of a list endpoint, used as {@code data} in {@link ApiResponse}.
 *
 * @param items      the page content
 * @param page       zero-based page index
 * @param size       requested page size
 * @param totalItems total matching items across all pages
 * @param totalPages {@code ceil(totalItems / size)}
 * @param sort       applied sort orders, e.g. {@code ["saleTime,desc"]}
 * @param <T>        item type
 */
@JsonPropertyOrder({"items", "page", "size", "totalItems", "totalPages", "sort"})
public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages, List<String> sort) {

    public PageResponse {
        items = List.copyOf(items);
        sort = List.copyOf(sort);
        if (page < 0) {
            throw new IllegalArgumentException("page must be >= 0");
        }
        if (size < 1) {
            throw new IllegalArgumentException("size must be >= 1");
        }
        if (totalItems < 0) {
            throw new IllegalArgumentException("totalItems must be >= 0");
        }
    }

    /** API view of a repository/service {@link Page}; sort orders are echoed as {@code field,dir}. */
    public static <T> PageResponse<T> from(Page<T> page) {
        Objects.requireNonNull(page, "page");
        return new PageResponse<>(page.content(), page.request().page(), page.request().size(),
                page.totalElements(), page.totalPages(), page.request().sort().toStrings());
    }

    /** Computes {@code totalPages} from the total and the page size. */
    public static <T> PageResponse<T> of(List<T> items, int page, int size, long totalItems, List<String> sort) {
        if (size < 1) {
            // Checked here too: the division below would otherwise fail first with "/ by zero".
            throw new IllegalArgumentException("size must be >= 1");
        }
        int totalPages = Math.toIntExact(Math.ceilDiv(totalItems, (long) size));
        return new PageResponse<>(items, page, size, totalItems, totalPages, sort);
    }

    /**
     * Converts the items (e.g. entities to DTOs) keeping the paging information.
     * {@code ? super T} accepts a mapper written for a supertype of {@code T};
     * {@code ? extends R} accepts one that returns a subtype of {@code R} (PECS).
     */
    public <R> PageResponse<R> map(Function<? super T, ? extends R> mapper) {
        Objects.requireNonNull(mapper, "mapper");
        List<R> mapped = items.stream().<R>map(mapper).toList();
        return new PageResponse<>(mapped, page, size, totalItems, totalPages, sort);
    }

    public boolean hasNext() {
        return page + 1 < totalPages;
    }
}
