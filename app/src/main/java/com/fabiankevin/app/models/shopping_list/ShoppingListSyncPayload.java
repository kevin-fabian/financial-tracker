package com.fabiankevin.app.models.shopping_list;

import com.fabiankevin.app.models.enums.ShoppingListStatus;
import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record ShoppingListSyncPayload(
        UUID id,
        UUID userId,
        String name,
        String description,
        UUID categoryId,
        ShoppingListStatus status,
        double budget,
        Double finalAmount,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt,
        UUID updatedByUserId) {

    public static ShoppingListSyncPayload from(ShoppingList shoppingList) {
        return ShoppingListSyncPayload.builder()
                .id(shoppingList.id())
                .userId(shoppingList.userId())
                .name(shoppingList.name())
                .description(shoppingList.description())
                .categoryId(shoppingList.category() != null ? shoppingList.category().id() : null)
                .status(shoppingList.status())
                .budget(shoppingList.budget())
                .finalAmount(shoppingList.finalAmount())
                .completedAt(shoppingList.completedAt())
                .createdAt(shoppingList.createdAt())
                .updatedAt(shoppingList.updatedAt())
                .updatedByUserId(shoppingList.updatedByUserId())
                .build();
    }
}