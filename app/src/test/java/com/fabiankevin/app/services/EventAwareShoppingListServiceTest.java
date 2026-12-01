package com.fabiankevin.app.services;

import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.ShoppingListEventPayload;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.ItemPriority;
import com.fabiankevin.app.models.enums.ShoppingListStatus;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.shopping_list.ShoppingItemSummary;
import com.fabiankevin.app.models.shopping_list.ShoppingListSummary;
import com.fabiankevin.app.services.shopping_list.commands.CompleteShoppingListCommand;
import com.fabiankevin.app.services.shopping_list.commands.CreateShoppingItemCommand;
import com.fabiankevin.app.services.shopping_list.commands.CreateShoppingListCommand;
import com.fabiankevin.app.services.shopping_list.commands.DeleteShoppingItemCommand;
import com.fabiankevin.app.services.shopping_list.commands.DeleteShoppingListCommand;
import com.fabiankevin.app.services.shopping_list.commands.UpdateShoppingItemCommand;
import com.fabiankevin.app.services.shopping_list.commands.UpdateShoppingListCommand;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventAwareShoppingListServiceTest {

    private final ShoppingListService delegate = mock(ShoppingListService.class);
    private final EventPublisher shoppingListEventPublisher = mock(EventPublisher.class);

    private final EventAwareShoppingListService service = new EventAwareShoppingListService(
            delegate, shoppingListEventPublisher
    );

    private User makeUser(UUID userId) {
        return User.builder()
                .id(userId)
                .firstName("John")
                .lastName("Doe")
                .build();
    }

    private Category makeCategory(UUID categoryId) {
        return Category.builder()
                .id(categoryId)
                .name("Groceries")
                .type(TransactionType.EXPENSE)
                .build();
    }

    private ShoppingListSummary makeShoppingListSummary(UUID listId, UUID userId, List<UUID> sharedWithUserIds) {
        return ShoppingListSummary.builder()
                .id(listId)
                .name("Test List")
                .description("Test description")
                .category(makeCategory(UUID.randomUUID()))
                .status(ShoppingListStatus.ACTIVE)
                .items(List.of())
                .user(makeUser(userId))
                .updatedByUserId(userId)
                .budget(100.0)
                .finalAmount(null)
                .completedAt(null)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .sharedWithUserIds(sharedWithUserIds)
                .build();
    }

    private ShoppingListSummary makeShoppingListSummary(UUID listId, UUID userId) {
        return makeShoppingListSummary(listId, userId, List.of());
    }

    @Nested
    class CreateShoppingList {

        @Test
        void givenNewList_shouldDelegateAndPublishCreatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID sharedId = UUID.randomUUID();
            CreateShoppingListCommand command = CreateShoppingListCommand.builder()
                    .id(listId)
                    .name("Groceries")
                    .description("Weekly groceries")
                    .userId(userId)
                    .budget(200.0)
                    .sharedWithUserIds(List.of(sharedId))
                    .build();

            ShoppingListSummary expected = makeShoppingListSummary(listId, userId, List.of(sharedId));

            when(delegate.createShoppingList(command)).thenReturn(expected);

            ShoppingListSummary result = service.createShoppingList(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<ShoppingListEventPayload> captor = ArgumentCaptor.forClass(ShoppingListEventPayload.class);
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedId), captor.capture());
            ShoppingListEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.SHOPPING_LIST_CREATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenListWithoutSharedUsers_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            CreateShoppingListCommand command = CreateShoppingListCommand.builder()
                    .id(listId)
                    .name("Groceries")
                    .userId(userId)
                    .budget(200.0)
                    .build();

            ShoppingListSummary expected = makeShoppingListSummary(listId, userId, List.of());

            when(delegate.createShoppingList(command)).thenReturn(expected);

            ShoppingListSummary result = service.createShoppingList(command);

            assertThat(result).isSameAs(expected);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class CompleteShoppingList {

        @Test
        void givenExistingList_shouldDelegateAndPublishCompletedEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID sharedId = UUID.randomUUID();
            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(listId)
                    .finalAmount(50.0)
                    .userId(userId)
                    .build();

            ShoppingListSummary expected = makeShoppingListSummary(listId, userId, List.of(sharedId));

            when(delegate.completeShoppingList(command)).thenReturn(expected);

            ShoppingListSummary result = service.completeShoppingList(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<ShoppingListEventPayload> captor = ArgumentCaptor.forClass(ShoppingListEventPayload.class);
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedId), captor.capture());
            ShoppingListEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.SHOPPING_LIST_COMPLETED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
        }

        @Test
        void givenListWithoutSharedUsers_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(listId)
                    .finalAmount(50.0)
                    .userId(userId)
                    .build();

            ShoppingListSummary expected = makeShoppingListSummary(listId, userId, List.of());

            when(delegate.completeShoppingList(command)).thenReturn(expected);

            ShoppingListSummary result = service.completeShoppingList(command);

            assertThat(result).isSameAs(expected);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class UpdateShoppingList {

        @Test
        void givenExistingList_shouldDelegateAndPublishUpdatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID sharedId = UUID.randomUUID();
            UpdateShoppingListCommand command = UpdateShoppingListCommand.builder()
                    .shoppingListId(listId)
                    .name("Updated Groceries")
                    .budget(300.0)
                    .userId(userId)
                    .build();

            ShoppingListSummary expected = makeShoppingListSummary(listId, userId, List.of(sharedId));

            when(delegate.updateShoppingList(command)).thenReturn(expected);

            ShoppingListSummary result = service.updateShoppingList(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<ShoppingListEventPayload> captor = ArgumentCaptor.forClass(ShoppingListEventPayload.class);
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedId), captor.capture());
            ShoppingListEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.SHOPPING_LIST_UPDATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
        }

        @Test
        void givenUpdateWithoutSharedUsers_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UpdateShoppingListCommand command = UpdateShoppingListCommand.builder()
                    .shoppingListId(listId)
                    .name("Updated Groceries")
                    .userId(userId)
                    .build();

            ShoppingListSummary expected = makeShoppingListSummary(listId, userId, List.of());

            when(delegate.updateShoppingList(command)).thenReturn(expected);

            ShoppingListSummary result = service.updateShoppingList(command);

            assertThat(result).isSameAs(expected);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class AddShoppingItem {

        @Test
        void givenNewItem_shouldDelegateAndPublishItemAddedEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID sharedId = UUID.randomUUID();
            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(1)
                    .unit("piece")
                    .price(2.5)
                    .shoppingListId(listId)
                    .addedBy(userId)
                    .priority(ItemPriority.MEDIUM)
                    .build();

            ShoppingListSummary summaryWithItem = ShoppingListSummary.builder()
                    .id(listId)
                    .name("Test List")
                    .description("Test description")
                    .category(makeCategory(UUID.randomUUID()))
                    .status(ShoppingListStatus.ACTIVE)
                    .items(List.of(ShoppingItemSummary.builder()
                            .id(itemId)
                            .name("Milk")
                            .category("Dairy")
                            .quantity(1)
                            .unit("piece")
                            .price(2.5)
                            .purchased(false)
                            .priority(ItemPriority.MEDIUM)
                            .notes(null)
                            .addedBy(makeUser(userId))
                            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .build()))
                    .user(makeUser(userId))
                    .updatedByUserId(userId)
                    .budget(100.0)
                    .finalAmount(null)
                    .completedAt(null)
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .sharedWithUserIds(List.of(sharedId))
                    .build();
            ShoppingItemSummary expectedResult = ShoppingItemSummary.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(1)
                    .unit("piece")
                    .price(2.5)
                    .purchased(false)
                    .priority(ItemPriority.MEDIUM)
                    .notes(null)
                    .addedBy(makeUser(userId))
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .build();

            when(delegate.addShoppingItem(command)).thenReturn(expectedResult);
            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(summaryWithItem));

            ShoppingItemSummary result = service.addShoppingItem(command);

            assertThat(result).isSameAs(expectedResult);
            ArgumentCaptor<ShoppingListEventPayload> captor = ArgumentCaptor.forClass(ShoppingListEventPayload.class);
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedId), captor.capture());
            ShoppingListEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.ITEM_ADDED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
        }

        @Test
        void givenItemWithNoSharedUsers_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(1)
                    .unit("piece")
                    .price(2.5)
                    .shoppingListId(listId)
                    .addedBy(userId)
                    .priority(ItemPriority.MEDIUM)
                    .build();

            ShoppingItemSummary expectedResult = ShoppingItemSummary.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(1)
                    .unit("piece")
                    .price(2.5)
                    .purchased(false)
                    .priority(ItemPriority.MEDIUM)
                    .notes(null)
                    .addedBy(makeUser(userId))
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .build();
            ShoppingListSummary summaryWithItem = ShoppingListSummary.builder()
                    .id(listId)
                    .name("Test List")
                    .description("Test description")
                    .category(makeCategory(UUID.randomUUID()))
                    .status(ShoppingListStatus.ACTIVE)
                    .items(List.of(ShoppingItemSummary.builder()
                            .id(itemId)
                            .name("Milk")
                            .category("Dairy")
                            .quantity(1)
                            .unit("piece")
                            .price(2.5)
                            .purchased(false)
                            .priority(ItemPriority.MEDIUM)
                            .notes(null)
                            .addedBy(makeUser(userId))
                            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .build()))
                    .user(makeUser(userId))
                    .updatedByUserId(userId)
                    .budget(100.0)
                    .finalAmount(null)
                    .completedAt(null)
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .sharedWithUserIds(List.of())
                    .build();

            when(delegate.addShoppingItem(command)).thenReturn(expectedResult);
            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(summaryWithItem));

            ShoppingItemSummary result = service.addShoppingItem(command);

            assertThat(result).isSameAs(expectedResult);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class UpdateShoppingItem {

        @Test
        void givenUpdatedItem_shouldDelegateAndPublishItemUpdatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID sharedId = UUID.randomUUID();
            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(listId)
                    .itemId(itemId)
                    .name("Organic Milk")
                    .quantity(2.0)
                    .userId(userId)
                    .build();

            ShoppingItemSummary expectedResult = ShoppingItemSummary.builder()
                    .id(itemId)
                    .name("Organic Milk")
                    .category("Dairy")
                    .quantity(2)
                    .unit("piece")
                    .price(2.5)
                    .purchased(false)
                    .priority(ItemPriority.MEDIUM)
                    .notes(null)
                    .addedBy(makeUser(userId))
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .build();
            ShoppingListSummary summaryWithItem = ShoppingListSummary.builder()
                    .id(listId)
                    .name("Test List")
                    .description("Test description")
                    .category(makeCategory(UUID.randomUUID()))
                    .status(ShoppingListStatus.ACTIVE)
                    .items(List.of(ShoppingItemSummary.builder()
                            .id(itemId)
                            .name("Organic Milk")
                            .category("Dairy")
                            .quantity(2)
                            .unit("piece")
                            .price(2.5)
                            .purchased(false)
                            .priority(ItemPriority.MEDIUM)
                            .notes(null)
                            .addedBy(makeUser(userId))
                            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .build()))
                    .user(makeUser(userId))
                    .updatedByUserId(userId)
                    .budget(100.0)
                    .finalAmount(null)
                    .completedAt(null)
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .sharedWithUserIds(List.of(sharedId))
                    .build();

            when(delegate.updateShoppingItem(command)).thenReturn(expectedResult);
            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(summaryWithItem));

            ShoppingItemSummary result = service.updateShoppingItem(command);

            assertThat(result).isSameAs(expectedResult);
            ArgumentCaptor<ShoppingListEventPayload> captor = ArgumentCaptor.forClass(ShoppingListEventPayload.class);
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedId), captor.capture());
            ShoppingListEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.ITEM_UPDATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
        }

        @Test
        void givenUpdateItemWithNoSharedUsers_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(listId)
                    .itemId(itemId)
                    .name("Organic Milk")
                    .userId(userId)
                    .build();

            ShoppingItemSummary expectedResult = ShoppingItemSummary.builder()
                    .id(itemId)
                    .name("Organic Milk")
                    .category("Dairy")
                    .quantity(1)
                    .unit("piece")
                    .price(2.5)
                    .purchased(false)
                    .priority(ItemPriority.MEDIUM)
                    .notes(null)
                    .addedBy(makeUser(userId))
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .build();
            ShoppingListSummary summaryWithItem = ShoppingListSummary.builder()
                    .id(listId)
                    .name("Test List")
                    .description("Test description")
                    .category(makeCategory(UUID.randomUUID()))
                    .status(ShoppingListStatus.ACTIVE)
                    .items(List.of(ShoppingItemSummary.builder()
                            .id(itemId)
                            .name("Organic Milk")
                            .category("Dairy")
                            .quantity(1)
                            .unit("piece")
                            .price(2.5)
                            .purchased(false)
                            .priority(ItemPriority.MEDIUM)
                            .notes(null)
                            .addedBy(makeUser(userId))
                            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .build()))
                    .user(makeUser(userId))
                    .updatedByUserId(userId)
                    .budget(100.0)
                    .finalAmount(null)
                    .completedAt(null)
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .sharedWithUserIds(List.of())
                    .build();

            when(delegate.updateShoppingItem(command)).thenReturn(expectedResult);
            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(summaryWithItem));

            ShoppingItemSummary result = service.updateShoppingItem(command);

            assertThat(result).isSameAs(expectedResult);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteShoppingItem {

        @Test
        void givenExistingItem_shouldRetrievePublishDeletedEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID sharedId = UUID.randomUUID();

            ShoppingListSummary summaryWithItem = ShoppingListSummary.builder()
                    .id(listId)
                    .name("Test List")
                    .description("Test description")
                    .category(makeCategory(UUID.randomUUID()))
                    .status(ShoppingListStatus.ACTIVE)
                    .items(List.of(ShoppingItemSummary.builder()
                            .id(itemId)
                            .name("Milk")
                            .category("Dairy")
                            .quantity(1)
                            .unit("piece")
                            .price(2.5)
                            .purchased(false)
                            .priority(ItemPriority.MEDIUM)
                            .notes(null)
                            .addedBy(makeUser(userId))
                            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .build()))
                    .user(makeUser(userId))
                    .updatedByUserId(userId)
                    .budget(100.0)
                    .finalAmount(null)
                    .completedAt(null)
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .sharedWithUserIds(List.of(sharedId))
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(listId)
                    .itemId(itemId)
                    .userId(userId)
                    .build();

            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(summaryWithItem));

            service.deleteShoppingItem(command);

            verify(delegate, times(1)).deleteShoppingItem(command);
            ArgumentCaptor<ShoppingListEventPayload> captor = ArgumentCaptor.forClass(ShoppingListEventPayload.class);
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedId), captor.capture());
            ShoppingListEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.ITEM_REMOVED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
        }

        @Test
        void givenDeleteItemWithNoSharedUsers_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            ShoppingListSummary summaryWithItem = ShoppingListSummary.builder()
                    .id(listId)
                    .name("Test List")
                    .description("Test description")
                    .category(makeCategory(UUID.randomUUID()))
                    .status(ShoppingListStatus.ACTIVE)
                    .items(List.of(ShoppingItemSummary.builder()
                            .id(itemId)
                            .name("Milk")
                            .category("Dairy")
                            .quantity(1)
                            .unit("piece")
                            .price(2.5)
                            .purchased(false)
                            .priority(ItemPriority.MEDIUM)
                            .notes(null)
                            .addedBy(makeUser(userId))
                            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                            .build()))
                    .user(makeUser(userId))
                    .updatedByUserId(userId)
                    .budget(100.0)
                    .finalAmount(null)
                    .completedAt(null)
                    .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                    .sharedWithUserIds(List.of())
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(listId)
                    .itemId(itemId)
                    .userId(userId)
                    .build();

            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(summaryWithItem));

            service.deleteShoppingItem(command);

            verify(delegate, times(1)).deleteShoppingItem(command);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteShoppingList {

        @Test
        void givenExistingList_shouldRetrieveAndPublishDeletedEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();
            UUID sharedId = UUID.randomUUID();

            ShoppingListSummary existing = makeShoppingListSummary(listId, userId, List.of(sharedId));

            DeleteShoppingListCommand command = DeleteShoppingListCommand.builder()
                    .shoppingListId(listId)
                    .userId(userId)
                    .build();

            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(existing));

            service.deleteShoppingList(command);

            verify(delegate, times(1)).deleteShoppingList(command);
            ArgumentCaptor<ShoppingListEventPayload> captor = ArgumentCaptor.forClass(ShoppingListEventPayload.class);
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedId), captor.capture());
            ShoppingListEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.SHOPPING_LIST_DELETED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(existing);
        }

        @Test
        void givenDeleteListWithNoSharedUsers_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID listId = UUID.randomUUID();

            ShoppingListSummary existing = makeShoppingListSummary(listId, userId, List.of());

            DeleteShoppingListCommand command = DeleteShoppingListCommand.builder()
                    .shoppingListId(listId)
                    .userId(userId)
                    .build();

            when(delegate.getShoppingListsByUserId(userId)).thenReturn(List.of(existing));

            service.deleteShoppingList(command);

            verify(delegate, times(1)).deleteShoppingList(command);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DelegationOnly {

        @Test
        void givenDeleteAllByUserId_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();

            service.deleteAllByUserId(userId);

            verify(delegate, times(1)).deleteAllByUserId(userId);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenGetShoppingListsByUserId_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            List<ShoppingListSummary> expected = List.of(
                    makeShoppingListSummary(UUID.randomUUID(), userId)
            );

            when(delegate.getShoppingListsByUserId(userId)).thenReturn(expected);

            List<ShoppingListSummary> result = service.getShoppingListsByUserId(userId);

            assertThat(result).isSameAs(expected);
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }
}
