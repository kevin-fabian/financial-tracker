package com.fabiankevin.app.models.shopping_list;

import com.fabiankevin.app.models.enums.ItemPriority;
import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record ShoppingItemSyncPayload(
        UUID id,
        UUID shoppingListId,
        String name,
        String category,
        double quantity,
        String unit,
        double price,
        boolean purchased,
        ItemPriority priority,
        String notes,
        UUID addedBy,
        Instant createdAt,
        Instant updatedAt) {

    public static ShoppingItemSyncPayload from(ShoppingItem item, UUID shoppingListId) {
        return ShoppingItemSyncPayload.builder()
                .id(item.id())
                .shoppingListId(shoppingListId)
                .name(item.name())
                .category(item.category())
                .quantity(item.quantity())
                .unit(item.unit())
                .price(item.price())
                .purchased(item.purchased())
                .priority(item.priority())
                .notes(item.notes())
                .addedBy(item.addedBy())
                .createdAt(item.createdAt())
                .updatedAt(item.updatedAt())
                .build();
    }
}