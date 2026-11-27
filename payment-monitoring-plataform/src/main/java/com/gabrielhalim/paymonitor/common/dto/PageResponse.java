package com.gabrielhalim.paymonitor.common.dto;

import java.util.List;

import org.springframework.data.domain.Page;

/** Stable JSON contract for paginated results, independent of Spring Data's Page serialization. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}