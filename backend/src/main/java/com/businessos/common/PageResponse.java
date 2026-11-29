package com.businessos.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * Stable API pagination response wrapping Spring Data {@link Page} metadata without
 * relying on unstable direct {@code PageImpl} serialization.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        int numberOfElements,
        boolean empty) {

    public PageResponse {
        content = content == null ? List.of() : List.copyOf(content);
    }

    public static <S, T> PageResponse<T> from(Page<S> source, Function<S, T> mapper) {
        List<T> items = source.getContent().stream()
                .map(mapper)
                .toList();
        return new PageResponse<>(
                items,
                source.getNumber(),
                source.getSize(),
                source.getTotalElements(),
                source.getTotalPages(),
                source.isFirst(),
                source.isLast(),
                source.getNumberOfElements(),
                source.isEmpty());
    }

    public static <T> PageResponse<T> from(Page<T> source) {
        return from(source, Function.identity());
    }
}
