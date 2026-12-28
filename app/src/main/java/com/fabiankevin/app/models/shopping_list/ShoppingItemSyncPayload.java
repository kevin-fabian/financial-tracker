package com.fabiankevin.app.models.shopping_list;

import com.fabiankevin.app.models.enums.ItemPriority;
import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record ShoppingItemSyncPayload(
        UUID id,
        UUID addedByUserId,
        UUID updatedByUserId,
        UUID shoppingListId,
        String name,
        String category,
        double quantity,
        String unit,
        double price,
        boolean purchased,
        ItemPriority priority,
        String notes,
        Instant createdAt,
        Instant updatedAt) {

    public static ShoppingItemSyncPayload from(ShoppingItem item, UUID shoppingListId) {
        return ShoppingItemSyncPayload.builder()
                .id(item.id())
                .addedByUserId(item.addedBy())
                .updatedByUserId(item.addedBy())
                .shoppingListId(shoppingListId)
                .name(item.name())
                .category(item.category())
                .quantity(item.quantity())
                .unit(item.unit())
                .price(item.price())
                .purchased(item.purchased())
                .priority(item.priority())
                .notes(item.notes())
                .createdAt(item.createdAt())
                .updatedAt(item.updatedAt())
                .build();
    }
}