package com.fabiankevin.app.models.shopping_list;

import com.fabiankevin.app.models.enums.ShoppingListStatus;
import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record ShoppingListSyncPayload(
        UUID id,
        UUID addedByUserId,
        UUID updatedByUserId,
        String name,
        String description,
        UUID categoryId,
        ShoppingListStatus status,
        double budget,
        Double finalAmount,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static ShoppingListSyncPayload from(ShoppingList shoppingList) {
        return ShoppingListSyncPayload.builder()
                .id(shoppingList.id())
                .addedByUserId(shoppingList.userId())
                .updatedByUserId(shoppingList.updatedByUserId())
                .name(shoppingList.name())
                .description(shoppingList.description())
                .categoryId(shoppingList.category() != null ? shoppingList.category().id() : null)
                .status(shoppingList.status())
                .budget(shoppingList.budget())
                .finalAmount(shoppingList.finalAmount())
                .completedAt(shoppingList.completedAt())
                .createdAt(shoppingList.createdAt())
                .updatedAt(shoppingList.updatedAt())
                .build();
    }
}