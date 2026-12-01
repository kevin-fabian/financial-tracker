package com.fabiankevin.app.services;

import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.ShoppingListEventPayload;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.shopping_list.ShoppingItemSummary;
import com.fabiankevin.app.models.shopping_list.ShoppingListSummary;
import com.fabiankevin.app.services.shopping_list.commands.CompleteShoppingListCommand;
import com.fabiankevin.app.services.shopping_list.commands.CreateShoppingItemCommand;
import com.fabiankevin.app.services.shopping_list.commands.CreateShoppingListCommand;
import com.fabiankevin.app.services.shopping_list.commands.DeleteShoppingItemCommand;
import com.fabiankevin.app.services.shopping_list.commands.DeleteShoppingListCommand;
import com.fabiankevin.app.services.shopping_list.commands.UpdateShoppingItemCommand;
import com.fabiankevin.app.services.shopping_list.commands.UpdateShoppingListCommand;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EventAwareShoppingListService implements ShoppingListService {
    private final ShoppingListService delegate;
    private final EventPublisher shoppingListEventPublisher;

    public EventAwareShoppingListService(
            @Qualifier("syncChangeAwareShoppingListService")
            ShoppingListService delegate,
            EventPublisher shoppingListEventPublisher) {
        this.delegate = delegate;
        this.shoppingListEventPublisher = shoppingListEventPublisher;
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        delegate.deleteAllByUserId(userId);
    }

    @Override
    @Transactional
    public ShoppingListSummary createShoppingList(CreateShoppingListCommand command) {
        ShoppingListSummary result = delegate.createShoppingList(command);
        publishEvents(result, EventAction.SHOPPING_LIST_CREATED, command.userId().toString());
        return result;
    }

    @Override
    @Transactional
    public ShoppingListSummary completeShoppingList(CompleteShoppingListCommand command) {
        ShoppingListSummary result = delegate.completeShoppingList(command);
        publishEvents(result, EventAction.SHOPPING_LIST_COMPLETED, command.userId().toString());
        return result;
    }

    @Override
    @Transactional
    public ShoppingListSummary updateShoppingList(UpdateShoppingListCommand command) {
        ShoppingListSummary result = delegate.updateShoppingList(command);
        publishEvents(result, EventAction.SHOPPING_LIST_UPDATED, command.userId().toString());
        return result;
    }

    @Override
    @Transactional
    public ShoppingItemSummary addShoppingItem(CreateShoppingItemCommand command) {
        ShoppingItemSummary result = delegate.addShoppingItem(command);
        List<ShoppingListSummary> lists = delegate.getShoppingListsByUserId(command.addedBy());
        lists.stream()
                .filter(list -> list.items().stream().anyMatch(item -> item.id().equals(command.id())))
                .findFirst()
                .ifPresent(summary -> publishEvents(summary, EventAction.ITEM_ADDED, command.addedBy().toString()));
        return result;
    }

    @Override
    @Transactional
    public ShoppingItemSummary updateShoppingItem(UpdateShoppingItemCommand command) {
        ShoppingItemSummary result = delegate.updateShoppingItem(command);
        List<ShoppingListSummary> lists = delegate.getShoppingListsByUserId(command.userId());
        lists.stream()
                .filter(list -> list.items().stream().anyMatch(item -> item.id().equals(command.itemId())))
                .findFirst()
                .ifPresent(summary -> publishEvents(summary, EventAction.ITEM_UPDATED, command.userId().toString()));
        return result;
    }

    @Override
    @Transactional
    public void deleteShoppingItem(DeleteShoppingItemCommand command) {
        List<ShoppingListSummary> lists = delegate.getShoppingListsByUserId(command.userId());
        ShoppingListSummary summary = lists.stream()
                .filter(list -> list.items().stream().anyMatch(item -> item.id().equals(command.itemId())))
                .findFirst()
                .orElse(null);
        delegate.deleteShoppingItem(command);
        if (summary != null) {
            publishEvents(summary, EventAction.ITEM_REMOVED, command.userId().toString());
        }
    }

    @Override
    @Transactional
    public void deleteShoppingList(DeleteShoppingListCommand command) {
        List<ShoppingListSummary> lists = delegate.getShoppingListsByUserId(command.userId());
        ShoppingListSummary summary = lists.stream()
                .filter(list -> list.id().equals(command.shoppingListId()))
                .findFirst()
                .orElse(null);
        delegate.deleteShoppingList(command);
        if (summary != null) {
            publishEvents(summary, EventAction.SHOPPING_LIST_DELETED, command.userId().toString());
        }
    }

    @Override
    public List<ShoppingListSummary> getShoppingListsByUserId(UUID userId) {
        return delegate.getShoppingListsByUserId(userId);
    }

    private void publishEvents(ShoppingListSummary summary, EventAction action, String actorId) {
        List<UUID> sharedWithUserIds = summary.sharedWithUserIds();
        if (sharedWithUserIds != null && !sharedWithUserIds.isEmpty()) {
            sharedWithUserIds.forEach(targetId ->
                    shoppingListEventPublisher.publish(targetId, new ShoppingListEventPayload(action, actorId, summary))
            );
        }
    }
}
