package com.fabiankevin.app.categories.domain.models;

import com.fabiankevin.app.models.enums.TransactionType;
import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record CategorySyncPayload(
        UUID id,
        UUID userId,
        String name,
        TransactionType type,
        String icon,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static CategorySyncPayload from(Category category) {
        return CategorySyncPayload.builder()
                .id(category.id())
                .userId(category.userId())
                .name(category.name())
                .type(category.type())
                .icon(category.icon())
                .active(category.active())
                .createdAt(category.createdAt())
                .updatedAt(category.updatedAt())
                .build();
    }
}