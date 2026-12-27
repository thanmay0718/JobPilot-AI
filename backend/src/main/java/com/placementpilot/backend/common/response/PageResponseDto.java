package com.placementpilot.backend.common.response;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Stable, explicit pagination response DTO eliminating Spring Data's
 * {@code PageImpl} direct-serialization warning while preserving the exact
 * top-level JSON contract expected by the React frontend and existing tests.
 */
public record PageResponseDto<T>(
        List<T> content,
        int number,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        boolean empty
) {
    public static <T> PageResponseDto<T> from(Page<T> page) {
        return new PageResponseDto<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast(),
                page.isEmpty()
        );
    }
}
