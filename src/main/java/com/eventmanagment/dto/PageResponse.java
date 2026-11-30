package com.eventmanagment.dto;

import java.util.List;

/**
 * Immutable generic pagination wrapper for scalable API responses.
 *
 * @param <T> element type in the current page
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious
) {
    public PageResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static <T> PageResponse<T> of(List<T> items, int page, int size, long totalElements) {
        int safeSize = Math.max(1, size);
        int totalPages = (int) Math.ceil((double) totalElements / safeSize);
        return new PageResponse<>(
                items,
                page,
                safeSize,
                totalElements,
                totalPages,
                page + 1 < totalPages,
                page > 0
        );
    }
}
