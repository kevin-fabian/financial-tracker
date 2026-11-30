package com.fabiankevin.app.services;

import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.domain.repositories.CategoryRepository;
import com.fabiankevin.app.clients.UserClient;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.ShoppingListEventPayload;
import com.fabiankevin.app.exceptions.EmptyShoppingListException;
import com.fabiankevin.app.exceptions.InvalidNotesException;
import com.fabiankevin.app.exceptions.ShoppingItemNotFoundException;
import com.fabiankevin.app.exceptions.ShoppingListNotFoundException;
import com.fabiankevin.app.exceptions.UnpurchasedItemsException;
import com.fabiankevin.app.exceptions.party.ForbiddenException;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.ItemPriority;
import com.fabiankevin.app.models.enums.ShoppingListStatus;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.shopping_list.ShoppingItem;
import com.fabiankevin.app.models.shopping_list.ShoppingItemSummary;
import com.fabiankevin.app.models.shopping_list.ShoppingList;
import com.fabiankevin.app.models.shopping_list.ShoppingListSummary;
import com.fabiankevin.app.persistence.ShoppingItemRepository;
import com.fabiankevin.app.persistence.ShoppingListRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefaultShoppingListServiceTest {
    private final ShoppingListRepository shoppingListRepository = mock(ShoppingListRepository.class);
    private final ShoppingItemRepository shoppingItemRepository = mock(ShoppingItemRepository.class);
    private final CategoryRepository categoryRepository = mock(CategoryRepository.class);
    private final UserClient userClient = mock(UserClient.class);
    private final EventPublisher shoppingListEventPublisher = mock(EventPublisher.class);

    private final ShoppingListService shoppingListService = new DefaultShoppingListService(
            shoppingListRepository,
            shoppingItemRepository,
            categoryRepository,
            userClient,
            shoppingListEventPublisher
    );

    @Nested
    class CreateShoppingList {
        @Test
        void givenValidCommand_shouldReturnSummary() {
            UUID userId = UUID.randomUUID();
            CreateShoppingListCommand command = CreateShoppingListCommand.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .userId(userId)
                    .budget(200.0)
                    .build();

            UUID generatedId = UUID.randomUUID();
            when(shoppingListRepository.save(any())).thenAnswer(invocation ->
                    ((ShoppingList) invocation.getArgument(0)).toBuilder().id(generatedId).build()
            );
            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));
            when(categoryRepository.findByIdAndUserId(any(), any()))
                    .thenReturn(Optional.of(Category.builder()
                                    .id(command.categoryId())
                                    .name("Groceries")
                                    .type(TransactionType.EXPENSE)
                            .build()));

            ShoppingListSummary created = shoppingListService.createShoppingList(command);

            // identity & ownership
            assertEquals(generatedId, created.id(), "id should be generated");
            assertEquals(userId, created.user().id(), "user should be enriched from UserClient");

            // list fields
            assertEquals("Groceries", created.name(), "name should match command");
            assertEquals("Weekly groceries", created.description(), "description should match command");
            assertEquals(ShoppingListStatus.ACTIVE, created.status(), "status should default to ACTIVE");
            assertEquals(200.0, created.budget(), "budget should match command");
            assertEquals(List.of(), created.items(), "items should be empty on creation");

            // completion & timestamps
            assertNull(created.completedAt(), "completedAt should be null on creation");
            assertNotNull(created.createdAt(), "createdAt should not be null");
            assertNotNull(created.updatedAt(), "updatedAt should not be null");

            // user enrichment
            assertNotNull(created.user(), "user should be enriched");
            assertEquals("John Doe", created.user().fullName(), "user fullName should be enriched");
            assertEquals("JD", created.user().initial(), "user initial should be enriched");

            ArgumentCaptor<ShoppingList> captor = ArgumentCaptor.forClass(ShoppingList.class);
            verify(shoppingListRepository, times(1)).save(captor.capture());
            assertEquals(ShoppingListStatus.ACTIVE, captor.getValue().status());
            verify(userClient, times(1)).getUsersByIds(List.of(userId));
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenCommandWithSharedUserIds_shouldPublishEvents() {
            UUID userId = UUID.randomUUID();
            UUID sharedUserId1 = UUID.randomUUID();
            UUID sharedUserId2 = UUID.randomUUID();
            CreateShoppingListCommand command = CreateShoppingListCommand.builder()
                    .name("Groceries")
                    .description("Weekly groceries")
                    .userId(userId)
                    .budget(200.0)
                    .sharedWithUserIds(List.of(sharedUserId1, sharedUserId2))
                    .build();

            UUID generatedId = UUID.randomUUID();
            when(shoppingListRepository.save(any())).thenAnswer(invocation ->
                    ((ShoppingList) invocation.getArgument(0)).toBuilder().id(generatedId).build()
            );
            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("John").lastName("Doe").build()));
            when(categoryRepository.findByIdAndUserId(any(), any()))
                    .thenReturn(Optional.of(Category.builder()
                                    .id(command.categoryId())
                                    .name("Groceries")
                                    .type(TransactionType.EXPENSE)
                                    .build()));

            ShoppingListSummary created = shoppingListService.createShoppingList(command);

            // identity & ownership
            assertEquals(generatedId, created.id(), "id should be generated");
            assertEquals(userId, created.user().id(), "user should be enriched from UserClient");

            // Event publisher should receive events for all shared users
            verify(shoppingListEventPublisher, times(2)).publish(
                    argThat(id -> id.equals(sharedUserId1) || id.equals(sharedUserId2)),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.SHOPPING_LIST_CREATED)
            );
        }

        @Test
        void givenBlankName_shouldThrowIllegalArgumentException() {
            CreateShoppingListCommand command = CreateShoppingListCommand.builder()
                    .name(" ")
                    .userId(UUID.randomUUID())
                    .build();

            assertThrows(IllegalArgumentException.class,
                    () -> shoppingListService.createShoppingList(command));

            verify(shoppingListRepository, never()).save(any());
            verify(userClient, never()).getUsersByIds(any());
        }
    }

    @Nested
    class UpdateShoppingList {
        @Test
        void givenValidCommand_shouldReturnSummary() {
            UUID userId = UUID.randomUUID();
            UUID shoppingListId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            Instant now = Instant.now();

            Category category = Category.builder()
                    .id(categoryId)
                    .name("Updated Category")
                    .type(TransactionType.EXPENSE)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Old Name")
                    .description("Old description")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .budget(100.0)
                    .category(category)
                    .items(new ArrayList<>())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            UpdateShoppingListCommand command = UpdateShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(userId)
                    .name("New Name")
                    .description("New description")
                    .budget(500.0)
                    .categoryId(categoryId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation ->
                    ((ShoppingList) invocation.getArgument(0)).toBuilder().category(category).build()
            );
            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("Jane").lastName("Smith").build()));
            when(categoryRepository.findByIdAndUserId(eq(categoryId), eq(userId)))
                    .thenReturn(Optional.of(category));

            ShoppingListSummary updated = shoppingListService.updateShoppingList(command);

            // identity & ownership
            assertEquals(shoppingListId, updated.id(), "id should be preserved");
            assertEquals(userId, updated.user().id(), "user should be enriched from UserClient");

            // updated fields
            assertEquals("New Name", updated.name(), "name should be updated");
            assertEquals("New description", updated.description(), "description should be updated");
            assertEquals(500.0, updated.budget(), "budget should be updated");
            assertEquals(category, updated.category(), "category should be updated");

            // unchanged fields
            assertEquals(ShoppingListStatus.ACTIVE, updated.status(), "status should remain ACTIVE");
            assertEquals(List.of(), updated.items(), "items should remain empty");

            // completion fields
            assertNull(updated.finalAmount(), "finalAmount should be null");
            assertNull(updated.completedAt(), "completedAt should be null");

            // timestamps
            assertNotNull(updated.createdAt(), "createdAt should be preserved");
            assertNotNull(updated.updatedAt(), "updatedAt should be updated");

            // user enrichment
            assertNotNull(updated.user(), "user should be enriched");
            assertEquals("Jane Smith", updated.user().fullName(), "user fullName should be enriched");
            assertEquals("JS", updated.user().initial(), "user initial should be enriched");
            assertNotNull(updated.updatedByUserId(), "updatedByUserId should be set");
            assertEquals(userId, updated.updatedByUserId(), "updatedByUserId should be the userId");

            ArgumentCaptor<ShoppingList> captor = ArgumentCaptor.forClass(ShoppingList.class);
            verify(shoppingListRepository, times(1)).update(captor.capture());
            ShoppingList savedList = captor.getValue();
            assertEquals("New Name", savedList.name(), "saved name should be updated");
            assertEquals("New description", savedList.description(), "saved description should be updated");
            assertEquals(500.0, savedList.budget(), "saved budget should be updated");
            assertEquals(category, savedList.category(), "saved category should be updated");

            verify(userClient, times(1)).getUsersByIds(List.of(userId));
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenUpdateWithSharedUserIds_shouldPublishEvents() {
            UUID userId = UUID.randomUUID();
            UUID shoppingListId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            UUID sharedUserId1 = UUID.randomUUID();
            UUID sharedUserId2 = UUID.randomUUID();
            Instant now = Instant.now();

            Category category = Category.builder()
                    .id(categoryId)
                    .name("Updated Category")
                    .type(TransactionType.EXPENSE)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Old Name")
                    .description("Old description")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .sharedWithUserIds(List.of(sharedUserId1, sharedUserId2))
                    .budget(100.0)
                    .category(category)
                    .items(new ArrayList<>())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            UpdateShoppingListCommand command = UpdateShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(userId)
                    .name("New Name")
                    .description("New description")
                    .budget(500.0)
                    .categoryId(categoryId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation ->
                    ((ShoppingList) invocation.getArgument(0)).toBuilder().category(category).build()
            );
            when(userClient.getUsersByIds(List.of(userId)))
                    .thenReturn(List.of(User.builder().id(userId).firstName("Jane").lastName("Smith").build()));
            when(categoryRepository.findByIdAndUserId(eq(categoryId), eq(userId)))
                    .thenReturn(Optional.of(category));

            ShoppingListSummary updated = shoppingListService.updateShoppingList(command);

            assertEquals(shoppingListId, updated.id(), "id should be preserved");
            assertEquals("New Name", updated.name(), "name should be updated");

            // Event publisher should receive events for all shared users
            verify(shoppingListEventPublisher, times(2)).publish(
                    argThat(id -> id.equals(sharedUserId1) || id.equals(sharedUserId2)),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.SHOPPING_LIST_UPDATED)
            );
        }

        @Test
        void givenListNotFound_shouldThrowAndDoesNotSave() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            UpdateShoppingListCommand command = UpdateShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(userId)
                    .name("Updated Name")
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.empty());

            assertThrows(ShoppingListNotFoundException.class,
                    () -> shoppingListService.updateShoppingList(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class AddShoppingItem {
        @Test
        void givenExistingList_shouldReturnAddedItem() {
            UUID shoppingListId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(addedBy)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();

            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .shoppingListId(shoppingListId)
                    .priority(ItemPriority.HIGH)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingItemRepository.save(any(ShoppingItem.class), any(ShoppingList.class))).thenAnswer(invocation ->
                    ((ShoppingItem) invocation.getArgument(0)).toBuilder().id(UUID.randomUUID()).build()
            );
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> {
                ShoppingList s = invocation.getArgument(0);
                List<ShoppingItem> items = new ArrayList<>(s.items());
                ShoppingItem last = items.getLast();
                items.set(items.size() - 1, last.toBuilder().id(UUID.randomUUID()).build());
                return s.toBuilder().items(items).build();
            });
            when(userClient.getUsersByIds(any()))
                    .thenReturn(List.of(User.builder().id(addedBy).firstName("John").lastName("Doe").build()));

            ShoppingItemSummary added = shoppingListService.addShoppingItem(command);

            // item fields
            assertNotNull(added.id(), "id should be generated");
            assertEquals("Milk", added.name(), "name should match command");
            assertEquals("Dairy", added.category(), "category should match command");
            assertEquals(2.0, added.quantity(), "quantity should match command");
            assertEquals("liters", added.unit(), "unit should match command");
            assertEquals(3.5, added.price(), "price should match command");
            assertFalse(added.purchased(), "purchased should default to false");
            assertEquals(ItemPriority.HIGH, added.priority(), "priority should match command");
            assertEquals("Whole milk", added.notes(), "notes should match command");
            assertNotNull(added.addedBy(), "addedBy user should be enriched");
            assertEquals("John", added.addedBy().firstName(), "addedBy first name should be enriched");
            assertEquals("Doe", added.addedBy().lastName(), "addedBy last name should be enriched");
            assertNotNull(added.createdAt(), "createdAt should not be null");
            assertNotNull(added.updatedAt(), "updatedAt should not be null");

            ArgumentCaptor<ShoppingItem> captor = ArgumentCaptor.forClass(ShoppingItem.class);
            verify(shoppingItemRepository, times(1)).save(captor.capture(), eq(existing));
            ShoppingItem savedItem = captor.getValue();
            assertEquals("Milk", savedItem.name(), "saved item name should match");
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenExistingListWithSharedUserIds_shouldPublishEvents() {
            UUID shoppingListId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            UUID sharedUserId1 = UUID.randomUUID();
            UUID sharedUserId2 = UUID.randomUUID();
            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(addedBy)
                    .sharedWithUserIds(List.of(sharedUserId1, sharedUserId2))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();

            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .shoppingListId(shoppingListId)
                    .priority(ItemPriority.HIGH)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingItemRepository.save(any(ShoppingItem.class), any(ShoppingList.class))).thenAnswer(invocation ->
                    ((ShoppingItem) invocation.getArgument(0)).toBuilder().id(UUID.randomUUID()).build()
            );
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> {
                ShoppingList s = invocation.getArgument(0);
                List<ShoppingItem> items = new ArrayList<>(s.items());
                ShoppingItem last = items.getLast();
                items.set(items.size() - 1, last.toBuilder().id(UUID.randomUUID()).build());
                return s.toBuilder().items(items).build();
            });
            when(userClient.getUsersByIds(any()))
                    .thenReturn(List.of(User.builder().id(addedBy).firstName("John").lastName("Doe").build()));

            ShoppingItemSummary added = shoppingListService.addShoppingItem(command);

            assertNotNull(added.id(), "id should be generated");
            assertEquals("Milk", added.name(), "name should match command");

            // Event publisher should receive events for all shared users
            verify(shoppingListEventPublisher, times(2)).publish(
                    argThat(id -> id.equals(sharedUserId1) || id.equals(sharedUserId2)),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.ITEM_ADDED)
            );
        }

        @Test
        void givenListWithExistingItemsAndSharedUsers_shouldPublishFullListSummary() {
            UUID shoppingListId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            UUID sharedUserId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(false)
                    .priority(ItemPriority.MEDIUM)
                    .addedBy(addedBy)
                    .createdAt(now.minusSeconds(300))
                    .updatedAt(now.minusSeconds(300))
                    .build();
            List<ShoppingItem> items = new ArrayList<>();
            items.add(existingItem);

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(addedBy)
                    .sharedWithUserIds(List.of(sharedUserId))
                    .items(items)
                    .createdAt(now.minusSeconds(600))
                    .updatedAt(now.minusSeconds(300))
                    .build();

            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .shoppingListId(shoppingListId)
                    .priority(ItemPriority.HIGH)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingItemRepository.save(any(ShoppingItem.class), any(ShoppingList.class))).thenAnswer(invocation ->
                    ((ShoppingItem) invocation.getArgument(0)).toBuilder().id(UUID.randomUUID()).build()
            );
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> {
                ShoppingList s = invocation.getArgument(0);
                return s.toBuilder().items(new ArrayList<>(s.items())).build();
            });
            when(userClient.getUsersByIds(any()))
                    .thenReturn(List.of(User.builder().id(addedBy).firstName("John").lastName("Doe").build()));

            ShoppingItemSummary added = shoppingListService.addShoppingItem(command);

            // item fields
            assertEquals("Milk", added.name(), "name should match command");
            assertEquals("Dairy", added.category(), "category should match command");
            assertEquals(2.0, added.quantity(), "quantity should match command");
            assertEquals("liters", added.unit(), "unit should match command");
            assertEquals(3.5, added.price(), "price should match command");
            assertFalse(added.purchased(), "purchased should default to false");
            assertEquals(ItemPriority.HIGH, added.priority(), "priority should match command");
            assertEquals("Whole milk", added.notes(), "notes should match command");
            assertNotNull(added.addedBy(), "addedBy user should be enriched");
            assertEquals("John", added.addedBy().firstName(), "addedBy first name should be enriched");
            assertEquals("Doe", added.addedBy().lastName(), "addedBy last name should be enriched");
            assertNotNull(added.createdAt(), "createdAt should not be null");
            assertNotNull(added.updatedAt(), "updatedAt should not be null");

            ArgumentCaptor<ShoppingItem> captor = ArgumentCaptor.forClass(ShoppingItem.class);
            verify(shoppingItemRepository, times(1)).save(captor.capture(), eq(existing));
            assertEquals("Milk", captor.getValue().name(), "saved item name should match");

            // Event publisher should receive the full list summary (all items) for shared users
            verify(shoppingListEventPublisher, times(1)).publish(
                    eq(sharedUserId),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.ITEM_ADDED
                                    && p.data().items().size() == 2)
            );
        }

        @Test
        void givenNotesExceedsMaxLength_shouldThrow() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();

            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("a".repeat(33))
                    .addedBy(userId)
                    .shoppingListId(shoppingListId)
                    .priority(ItemPriority.HIGH)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(InvalidNotesException.class,
                    () -> shoppingListService.addShoppingItem(command));

            verify(shoppingListRepository, never()).save(any());
        }

        @Test
        void givenListNotFound_shouldThrowAndDoesNotSave() {
            UUID shoppingListId = UUID.randomUUID();
            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .name("Milk")
                    .addedBy(UUID.randomUUID())
                    .shoppingListId(shoppingListId)
                    .priority(ItemPriority.HIGH)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.empty());

            assertThrows(ShoppingListNotFoundException.class,
                    () -> shoppingListService.addShoppingItem(command));

            verify(shoppingListRepository, never()).save(any());
        }

        @Test
        void givenSharedUserAsAddedBy_shouldSucceed() {
            UUID shoppingListId = UUID.randomUUID();
            UUID listOwner = UUID.randomUUID();
            UUID sharedUser = UUID.randomUUID();
            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwner)
                    .sharedWithUserIds(List.of(sharedUser))
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();

            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .addedBy(sharedUser)
                    .shoppingListId(shoppingListId)
                    .priority(ItemPriority.HIGH)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingItemRepository.save(any(ShoppingItem.class), any(ShoppingList.class))).thenAnswer(invocation ->
                    ((ShoppingItem) invocation.getArgument(0)).toBuilder().id(UUID.randomUUID()).build()
            );
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> {
                ShoppingList s = invocation.getArgument(0);
                List<ShoppingItem> items = new ArrayList<>(s.items());
                ShoppingItem last = items.getLast();
                items.set(items.size() - 1, last.toBuilder().id(UUID.randomUUID()).build());
                return s.toBuilder().items(items).build();
            });
            when(userClient.getUsersByIds(any()))
                    .thenReturn(List.of(User.builder().id(sharedUser).firstName("Jane").lastName("Smith").build()));

            ShoppingItemSummary added = shoppingListService.addShoppingItem(command);

            assertNotNull(added.id(), "id should be generated");
            assertEquals("Milk", added.name(), "name should match command");
            assertEquals(sharedUser, added.addedBy().id(), "addedBy should be the shared user");

            ArgumentCaptor<ShoppingItem> captor = ArgumentCaptor.forClass(ShoppingItem.class);
            verify(shoppingItemRepository, times(1)).save(captor.capture(), eq(existing));
            assertEquals("Milk", captor.getValue().name(), "saved item name should match");
            verify(shoppingListEventPublisher, times(1)).publish(eq(sharedUser), any());
        }

        @Test
        void givenWrongUserAsAddedBy_shouldThrowForbiddenException() {
            UUID shoppingListId = UUID.randomUUID();
            UUID listOwner = UUID.randomUUID();
            UUID wrongUserId = UUID.randomUUID();
            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwner)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();

            CreateShoppingItemCommand command = CreateShoppingItemCommand.builder()
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .notes("Whole milk")
                    .addedBy(wrongUserId)
                    .shoppingListId(shoppingListId)
                    .priority(ItemPriority.HIGH)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(ForbiddenException.class,
                    () -> shoppingListService.addShoppingItem(command));

            verify(shoppingItemRepository, never()).save(any(), any());
            verify(shoppingListRepository, never()).update(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteShoppingList {
        @Test
        void givenExistingList_shouldDeleteAndPublishEvent() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            DeleteShoppingListCommand command = DeleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            shoppingListService.deleteShoppingList(command);

            ArgumentCaptor<UUID> idCaptor = ArgumentCaptor.forClass(UUID.class);
            verify(shoppingListRepository, times(1)).deleteById(idCaptor.capture());
            assertEquals(shoppingListId, idCaptor.getValue(), "repository should receive the correct id");
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenListWithSharedUserIds_shouldPublishEvents() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID sharedUserId1 = UUID.randomUUID();
            UUID sharedUserId2 = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .sharedWithUserIds(List.of(sharedUserId1, sharedUserId2))
                    .items(new ArrayList<>())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            DeleteShoppingListCommand command = DeleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            shoppingListService.deleteShoppingList(command);

            ArgumentCaptor<UUID> idCaptor = ArgumentCaptor.forClass(UUID.class);
            verify(shoppingListRepository, times(1)).deleteById(idCaptor.capture());
            assertEquals(shoppingListId, idCaptor.getValue(), "repository should receive the correct id");

            // Event publisher should receive events for all shared users
            verify(shoppingListEventPublisher, times(2)).publish(
                    argThat(id -> id.equals(sharedUserId1) || id.equals(sharedUserId2)),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.SHOPPING_LIST_DELETED)
            );
        }

        @Test
        void givenListNotFound_shouldThrowAndDoesNotDelete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            DeleteShoppingListCommand command = DeleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.empty());

            assertThrows(ShoppingListNotFoundException.class,
                    () -> shoppingListService.deleteShoppingList(command));

            verify(shoppingListRepository, never()).deleteById(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenListWithSharedUserIds_shouldDeleteAndPublishEvents() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID sharedUserId1 = UUID.randomUUID();
            UUID sharedUserId2 = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .sharedWithUserIds(List.of(sharedUserId1, sharedUserId2))
                    .items(new ArrayList<>())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            DeleteShoppingListCommand command = DeleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(sharedUserId1)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            shoppingListService.deleteShoppingList(command);

            ArgumentCaptor<UUID> idCaptor = ArgumentCaptor.forClass(UUID.class);
            verify(shoppingListRepository, times(1)).deleteById(idCaptor.capture());
            assertEquals(shoppingListId, idCaptor.getValue(), "repository should receive the correct id");

            // Event publisher should receive events for all shared users
            verify(shoppingListEventPublisher, times(2)).publish(
                    argThat(id -> id.equals(sharedUserId1) || id.equals(sharedUserId2)),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.SHOPPING_LIST_DELETED)
            );
        }

        @Test
        void givenWrongUser_shouldThrowAndDoesNotDelete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID ownerUserId = UUID.randomUUID();
            UUID wrongUserId = UUID.randomUUID();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(ownerUserId)
                    .items(new ArrayList<>())
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();

            DeleteShoppingListCommand command = DeleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .userId(wrongUserId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(ForbiddenException.class,
                    () -> shoppingListService.deleteShoppingList(command));

            verify(shoppingListRepository, never()).deleteById(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class CompleteShoppingList {
        @Test
        void givenAllItemsPurchased_shouldReturnSummary() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem item1 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem item2 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(List.of(item1, item2))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .finalAmount(6.0)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(userId).firstName("John").lastName("Doe").build(),
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build()
            ));

            ShoppingListSummary completed = shoppingListService.completeShoppingList(command);

            // identity & ownership
            assertEquals(shoppingListId, completed.id(), "id should be preserved");
            assertEquals(userId, completed.user().id(), "user should be enriched from UserClient");

            // completion fields
            assertEquals(ShoppingListStatus.COMPLETED, completed.status(), "status should be COMPLETED");
            assertEquals(6.0, completed.finalAmount(), "finalAmount should match command");
            assertNotNull(completed.completedAt(), "completedAt should be set");
            assertNotNull(completed.updatedAt(), "updatedAt should be updated");

            // items preserved
            assertEquals(2, completed.items().size(), "items should be preserved");
            assertTrue(completed.items().stream().allMatch(ShoppingItemSummary::purchased),
                    "all items should remain purchased");

            // user enrichment
            assertNotNull(completed.user(), "user should be enriched");
            assertEquals("John Doe", completed.user().fullName(), "user fullName should be enriched");
            assertEquals("JD", completed.user().initial(), "user initial should be enriched");
            assertNotNull(completed.updatedByUserId(), "updatedByUserId should be set");
            assertEquals(userId, completed.updatedByUserId(), "updatedByUserId should be the userId");

            ArgumentCaptor<ShoppingList> captor = ArgumentCaptor.forClass(ShoppingList.class);
            verify(shoppingListRepository, times(1)).update(captor.capture());
            ShoppingList savedList = captor.getValue();
            assertEquals(ShoppingListStatus.COMPLETED, savedList.status(), "saved status should be COMPLETED");
            assertEquals(6.0, savedList.finalAmount(), "saved finalAmount should match command");
            assertNotNull(savedList.completedAt(), "saved completedAt should be set");

            verify(userClient, times(1)).getUsersByIds(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenListCreatedBySharedUser_shouldSucceed() {
            UUID shoppingListId = UUID.randomUUID();
            UUID listOwner = UUID.randomUUID();
            UUID sharedUser = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem item1 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem item2 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwner)
                    .sharedWithUserIds(List.of(sharedUser))
                    .items(List.of(item1, item2))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .finalAmount(6.0)
                    .userId(sharedUser)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(listOwner).firstName("John").lastName("Doe").build(),
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build(),
                    User.builder().id(sharedUser).firstName("Alice").lastName("Brown").build()
            ));

            ShoppingListSummary completed = shoppingListService.completeShoppingList(command);

            // identity & ownership
            assertEquals(shoppingListId, completed.id(), "id should be preserved");
            assertEquals(listOwner, completed.user().id(), "user should be the list owner (resolved by toSummary)");

            // completion fields
            assertEquals(ShoppingListStatus.COMPLETED, completed.status(), "status should be COMPLETED");
            assertEquals(6.0, completed.finalAmount(), "finalAmount should match command");
            assertNotNull(completed.completedAt(), "completedAt should be set");
            assertNotNull(completed.updatedAt(), "updatedAt should be updated");

            // items preserved
            assertEquals(2, completed.items().size(), "items should be preserved");
            assertTrue(completed.items().stream().allMatch(ShoppingItemSummary::purchased),
                    "all items should remain purchased");

            // user enrichment — toSummary resolves the list owner, not the completing user
            assertNotNull(completed.user(), "user should be enriched");
            assertEquals("John Doe", completed.user().fullName(), "user fullName should be the list owner");
            assertEquals("JD", completed.user().initial(), "user initial should be the list owner");
            assertNotNull(completed.updatedByUserId(), "updatedByUserId should be set");
            assertEquals(sharedUser, completed.updatedByUserId(), "updatedByUserId should be the completing shared user");

            ArgumentCaptor<ShoppingList> captor = ArgumentCaptor.forClass(ShoppingList.class);
            verify(shoppingListRepository, times(1)).update(captor.capture());
            ShoppingList savedList = captor.getValue();
            assertEquals(ShoppingListStatus.COMPLETED, savedList.status(), "saved status should be COMPLETED");
            assertEquals(6.0, savedList.finalAmount(), "saved finalAmount should match command");
            assertNotNull(savedList.completedAt(), "saved completedAt should be set");

            // Event publisher should receive an event for the shared user
            verify(shoppingListEventPublisher, times(1)).publish(
                    eq(sharedUser),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.SHOPPING_LIST_COMPLETED)
            );
        }

        @Test
        void givenAllItemsPurchasedWithSharedUserIds_shouldPublishEvents() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID sharedUserId1 = UUID.randomUUID();
            UUID sharedUserId2 = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem item1 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem item2 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .sharedWithUserIds(List.of(sharedUserId1, sharedUserId2))
                    .items(List.of(item1, item2))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .finalAmount(6.0)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(userId).firstName("John").lastName("Doe").build(),
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build()
            ));

            ShoppingListSummary completed = shoppingListService.completeShoppingList(command);

            assertEquals(shoppingListId, completed.id(), "id should be preserved");
            assertEquals(ShoppingListStatus.COMPLETED, completed.status(), "status should be COMPLETED");

            // Event publisher should receive events for all shared users
            verify(shoppingListEventPublisher, times(2)).publish(
                    argThat(id -> id.equals(sharedUserId1) || id.equals(sharedUserId2)),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.SHOPPING_LIST_COMPLETED)
            );
        }

        @Test
        void givenListNotFound_shouldThrowAndDoesNotComplete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .finalAmount(10.0)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.empty());

            assertThrows(ShoppingListNotFoundException.class,
                    () -> shoppingListService.completeShoppingList(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenWrongUser_shouldThrowAndDoesNotComplete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID ownerUserId = UUID.randomUUID();
            UUID wrongUserId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(ownerUserId)
                    .items(new ArrayList<>())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .finalAmount(10.0)
                    .userId(wrongUserId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(ForbiddenException.class,
                    () -> shoppingListService.completeShoppingList(command));

            verify(shoppingListRepository, never()).update(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenEmptyItems_shouldThrowAndDoesNotComplete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .finalAmount(10.0)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(EmptyShoppingListException.class,
                    () -> shoppingListService.completeShoppingList(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenUnpurchasedItems_shouldThrowAndDoesNotComplete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem item1 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(true)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem item2 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(List.of(item1, item2))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            CompleteShoppingListCommand command = CompleteShoppingListCommand.builder()
                    .shoppingListId(shoppingListId)
                    .finalAmount(10.0)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(UnpurchasedItemsException.class,
                    () -> shoppingListService.completeShoppingList(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class UpdateShoppingItem {
        @Test
        void givenExistingItem_shouldReturnSummary() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(List.of(existingItem))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .name("Skim Milk")
                    .unit("gallons")
                    .purchased(true)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(shoppingItemRepository.update(any(ShoppingItem.class), any(ShoppingList.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build(),
                    User.builder().id(userId).firstName("John").lastName("Doe").build()
            ));

            ShoppingItemSummary updated = shoppingListService.updateShoppingItem(command);

            // identity & ownership
            assertEquals(itemId, updated.id(), "id should be preserved");
            assertEquals(addedBy, updated.addedBy().id(), "addedBy should be preserved");

            // updated fields
            assertEquals("Skim Milk", updated.name(), "name should be updated");
            assertEquals(2.0, updated.quantity(), "quantity should be unchanged");
            assertEquals("gallons", updated.unit(), "unit should be updated");
            assertEquals(3.5, updated.price(), "price should be unchanged");
            assertEquals("Whole milk", updated.notes(), "notes should be unchanged");
            assertEquals(ItemPriority.HIGH, updated.priority(), "priority should be unchanged");
            assertTrue(updated.purchased(), "purchased should be updated to true");

            // timestamps
            assertNotNull(updated.createdAt(), "createdAt should be preserved");
            assertNotNull(updated.updatedAt(), "updatedAt should be updated");

            ArgumentCaptor<ShoppingItem> captor = ArgumentCaptor.forClass(ShoppingItem.class);
            verify(shoppingItemRepository, times(1)).update(captor.capture(), any(ShoppingList.class));
            ShoppingItem savedItem = captor.getValue();
            assertEquals("Skim Milk", savedItem.name(), "saved name should be updated");
            assertEquals(2.0, savedItem.quantity(), "saved quantity should be unchanged");
            assertTrue(savedItem.purchased(), "saved purchased should be true");

            verify(userClient, times(1)).getUsersByIds(List.of(addedBy));
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenItemAddedBySharedUser_shouldSucceed() {
            UUID shoppingListId = UUID.randomUUID();
            UUID listOwner = UUID.randomUUID();
            UUID sharedUser = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .notes("Whole milk")
                    .addedBy(sharedUser)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwner)
                    .sharedWithUserIds(List.of(sharedUser))
                    .items(List.of(existingItem))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(sharedUser)
                    .name("Skim Milk")
                    .purchased(true)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(shoppingItemRepository.update(any(ShoppingItem.class), any(ShoppingList.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(sharedUser).firstName("Jane").lastName("Smith").build(),
                    User.builder().id(listOwner).firstName("John").lastName("Doe").build()
            ));

            ShoppingItemSummary updated = shoppingListService.updateShoppingItem(command);

            // identity & ownership
            assertEquals(itemId, updated.id(), "id should be preserved");
            assertEquals(sharedUser, updated.addedBy().id(), "addedBy should be preserved");

            // updated fields
            assertEquals("Skim Milk", updated.name(), "name should be updated");
            assertEquals(2.0, updated.quantity(), "quantity should be unchanged");
            assertTrue(updated.purchased(), "purchased should be updated to true");

            // timestamps
            assertNotNull(updated.createdAt(), "createdAt should be preserved");
            assertNotNull(updated.updatedAt(), "updatedAt should be updated");

            ArgumentCaptor<ShoppingItem> captor = ArgumentCaptor.forClass(ShoppingItem.class);
            verify(shoppingItemRepository, times(1)).update(captor.capture(), any(ShoppingList.class));
            ShoppingItem savedItem = captor.getValue();
            assertEquals("Skim Milk", savedItem.name(), "saved name should be updated");
            assertTrue(savedItem.purchased(), "saved purchased should be true");

            verify(userClient, times(1)).getUsersByIds(List.of(sharedUser));
            // Event publisher should receive an event for the shared user
            verify(shoppingListEventPublisher, times(1)).publish(
                    eq(sharedUser),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.ITEM_UPDATED)
            );
        }

        @Test
        void givenListWithExistingItemsAndSharedUsers_shouldPublishFullListSummary() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            UUID otherItemId = UUID.randomUUID();
            UUID sharedUserId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem otherItem = ShoppingItem.builder()
                    .id(otherItemId)
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.MEDIUM)
                    .addedBy(addedBy)
                    .createdAt(now.minusSeconds(300))
                    .updatedAt(now.minusSeconds(300))
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .sharedWithUserIds(List.of(sharedUserId))
                    .items(List.of(existingItem, otherItem))
                    .createdAt(now.minusSeconds(600))
                    .updatedAt(now)
                    .build();

            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .purchased(true)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(shoppingItemRepository.update(any(ShoppingItem.class), any(ShoppingList.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build(),
                    User.builder().id(userId).firstName("John").lastName("Doe").build()
            ));

            ShoppingItemSummary updated = shoppingListService.updateShoppingItem(command);

            // Verify returned item
            assertEquals(itemId, updated.id(), "id should be preserved");
            assertTrue(updated.purchased(), "purchased should be updated to true");
            assertEquals("Milk", updated.name(), "name should be unchanged");

            // Event publisher should receive the full list summary (all items) for shared users
            verify(shoppingListEventPublisher, times(1)).publish(
                    eq(sharedUserId),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.ITEM_UPDATED
                                    && p.data().items().size() == 2)
            );
        }

        @Test
        void givenExistingListWithSharedUserIds_shouldPublishEvents() {
            // Given
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            UUID otherItemId = UUID.randomUUID();
            Instant now = Instant.now();
            List<UUID> sharedUserIds = List.of(UUID.randomUUID(), UUID.randomUUID());

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .notes("Whole milk")
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem otherItem = ShoppingItem.builder()
                    .id(otherItemId)
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.MEDIUM)
                    .addedBy(addedBy)
                    .createdAt(now.minusSeconds(300))
                    .updatedAt(now.minusSeconds(300))
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(List.of(existingItem, otherItem))
                    .sharedWithUserIds(sharedUserIds)
                    .createdAt(now.minusSeconds(600))
                    .updatedAt(now)
                    .build();

            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .purchased(true)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(shoppingListRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(shoppingItemRepository.update(any(ShoppingItem.class), any(ShoppingList.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build(),
                    User.builder().id(userId).firstName("John").lastName("Doe").build()
            ));

            ShoppingItemSummary updated = shoppingListService.updateShoppingItem(command);

            // Verify returned item
            assertEquals(itemId, updated.id(), "id should be preserved");
            assertTrue(updated.purchased(), "purchased should be updated to true");
            assertEquals("Milk", updated.name(), "name should be unchanged");

            // Event published to all shared users
            verify(shoppingListEventPublisher, times(2)).publish(any(), any());
            verify(shoppingListEventPublisher, atLeastOnce()).publish(argThat(targetId ->
                            targetId.equals(sharedUserIds.getFirst()) || targetId.equals(sharedUserIds.get(1))
            ), any());
        }

        @Test
        void givenListNotFound_shouldThrowAndDoesNotUpdate() {
            UUID shoppingListId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .name("Updated Name")
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.empty());

            assertThrows(ShoppingListNotFoundException.class,
                    () -> shoppingListService.updateShoppingItem(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenWrongUser_shouldThrowAndDoesNotUpdate() {
            UUID shoppingListId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID ownerUserId = UUID.randomUUID();
            UUID wrongUserId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(ownerUserId)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(ownerUserId)
                    .items(List.of(existingItem))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(wrongUserId)
                    .name("Updated Name")
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(ForbiddenException.class,
                    () -> shoppingListService.updateShoppingItem(command));

            verify(shoppingListRepository, never()).update(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenItemNotFound_shouldThrowAndDoesNotUpdate() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID wrongItemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(List.of(existingItem))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            UpdateShoppingItemCommand command = UpdateShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(wrongItemId)
                    .userId(userId)
                    .name("Updated Name")
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(ShoppingItemNotFoundException.class,
                    () -> shoppingListService.updateShoppingItem(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteShoppingItem {
        @Test
        void givenExistingItem_shouldDeleteAndPublishEvent() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            UUID otherUserId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem item1 = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem item2 = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.MEDIUM)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .sharedWithUserIds(List.of(otherUserId))
                    .items(new ArrayList<>(List.of(item1, item2)))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(userId).firstName("John").lastName("Doe").build(),
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build()
            ));

            shoppingListService.deleteShoppingItem(command);

            // verify item was deleted from item repository
            verify(shoppingItemRepository, times(1)).deleteById(itemId);

            // verify event published with ITEM_REMOVED action
            verify(shoppingListEventPublisher, times(1)).publish(
                    eq(otherUserId),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.ITEM_REMOVED)
            );
        }

        @Test
        void givenListWithMultipleItemsAndSharedUsers_shouldPublishFullListSummary() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID otherItemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            UUID sharedUserId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem item1 = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem item2 = ShoppingItem.builder()
                    .id(otherItemId)
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.MEDIUM)
                    .addedBy(addedBy)
                    .createdAt(now.minusSeconds(300))
                    .updatedAt(now.minusSeconds(300))
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .sharedWithUserIds(List.of(sharedUserId))
                    .items(new ArrayList<>(List.of(item1, item2)))
                    .createdAt(now.minusSeconds(600))
                    .updatedAt(now)
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(userId).firstName("John").lastName("Doe").build(),
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build()
            ));

            shoppingListService.deleteShoppingItem(command);

            // verify item was deleted from item repository
            verify(shoppingItemRepository, times(1)).deleteById(itemId);

            // Event publisher should receive the full list summary (all remaining items) for shared users
            verify(shoppingListEventPublisher, times(1)).publish(
                    eq(sharedUserId),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.ITEM_REMOVED
                                    && p.data().items().size() == 1)
            );
        }

        @Test
        void givenExistingListWithSharedUserIds_shouldPublishEvents() {
            // Given
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID otherItemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();
            List<UUID> sharedUserIds = List.of(UUID.randomUUID(), UUID.randomUUID());

            ShoppingItem item1 = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingItem item2 = ShoppingItem.builder()
                    .id(otherItemId)
                    .name("Bread")
                    .category("Bakery")
                    .quantity(1.0)
                    .unit("loaf")
                    .price(2.5)
                    .purchased(true)
                    .priority(ItemPriority.MEDIUM)
                    .addedBy(addedBy)
                    .createdAt(now.minusSeconds(300))
                    .updatedAt(now.minusSeconds(300))
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(item1, item2)))
                    .sharedWithUserIds(sharedUserIds)
                    .createdAt(now.minusSeconds(600))
                    .updatedAt(now)
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));
            when(userClient.getUsersByIds(any())).thenReturn(List.of(
                    User.builder().id(userId).firstName("John").lastName("Doe").build(),
                    User.builder().id(addedBy).firstName("Jane").lastName("Smith").build()
            ));

            shoppingListService.deleteShoppingItem(command);

            // verify item was deleted from item repository
            verify(shoppingItemRepository, times(1)).deleteById(itemId);

            // Event published to all shared users
            verify(shoppingListEventPublisher, times(2)).publish(any(), any());
            verify(shoppingListEventPublisher, atLeastOnce()).publish(argThat(targetId ->
                            targetId.equals(sharedUserIds.getFirst()) || targetId.equals(sharedUserIds.get(1))
            ), any());
        }

        @Test
        void givenListNotFound_shouldThrowAndDoesNotDelete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.empty());

            assertThrows(ShoppingListNotFoundException.class,
                    () -> shoppingListService.deleteShoppingItem(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenWrongUser_shouldThrowAndDoesNotDelete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID ownerUserId = UUID.randomUUID();
            UUID wrongUserId = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(ownerUserId)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(ownerUserId)
                    .items(List.of(existingItem))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(wrongUserId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(ForbiddenException.class,
                    () -> shoppingListService.deleteShoppingItem(command));

            verify(shoppingListRepository, never()).update(any());
            verify(shoppingItemRepository, never()).deleteById(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenSharedUser_shouldDeleteAndPublishEvent() {
            UUID shoppingListId = UUID.randomUUID();
            UUID listOwner = UUID.randomUUID();
            UUID sharedUser = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem item = ShoppingItem.builder()
                    .id(itemId)
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(listOwner)
                    .sharedWithUserIds(List.of(sharedUser))
                    .items(new ArrayList<>(List.of(item)))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(itemId)
                    .userId(sharedUser)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            shoppingListService.deleteShoppingItem(command);

            verify(shoppingItemRepository, times(1)).deleteById(itemId);
            verify(shoppingListRepository, times(1)).update(any());
            verify(shoppingListEventPublisher, times(1)).publish(
                    eq(sharedUser),
                    argThat(payload ->
                            payload instanceof ShoppingListEventPayload p
                                    && p.action() == EventAction.ITEM_REMOVED)
            );
        }

        @Test
        void givenItemNotFound_shouldThrowAndDoesNotDelete() {
            UUID shoppingListId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID wrongItemId = UUID.randomUUID();
            UUID addedBy = UUID.randomUUID();
            Instant now = Instant.now();

            ShoppingItem existingItem = ShoppingItem.builder()
                    .id(UUID.randomUUID())
                    .name("Milk")
                    .category("Dairy")
                    .quantity(2.0)
                    .unit("liters")
                    .price(3.5)
                    .purchased(false)
                    .priority(ItemPriority.HIGH)
                    .addedBy(addedBy)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            ShoppingList existing = ShoppingList.builder()
                    .id(shoppingListId)
                    .name("Groceries")
                    .status(ShoppingListStatus.ACTIVE)
                    .userId(userId)
                    .items(new ArrayList<>(List.of(existingItem)))
                    .createdAt(now)
                    .updatedAt(now)
                    .build();

            DeleteShoppingItemCommand command = DeleteShoppingItemCommand.builder()
                    .shoppingListId(shoppingListId)
                    .itemId(wrongItemId)
                    .userId(userId)
                    .build();

            when(shoppingListRepository.findById(shoppingListId)).thenReturn(Optional.of(existing));

            assertThrows(ShoppingItemNotFoundException.class,
                    () -> shoppingListService.deleteShoppingItem(command));

            verify(shoppingListRepository, never()).save(any());
            verify(shoppingListEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteAllByUserId {

        @Test
        void givenUserIdWithShoppingLists_shouldSucceed() {
            UUID userId = UUID.randomUUID();
            ArgumentCaptor<UUID> idCaptor = ArgumentCaptor.forClass(UUID.class);

            shoppingListService.deleteAllByUserId(userId);

            verify(shoppingListRepository, times(1)).deleteAllByUserId(idCaptor.capture());
            assertEquals(userId, idCaptor.getValue(), "Repository should receive the correct user id");
        }

        @Test
        void givenUserIdWithoutShoppingLists_shouldSucceed() {
            UUID userId = UUID.randomUUID();

            shoppingListService.deleteAllByUserId(userId);

            verify(shoppingListRepository, times(1)).deleteAllByUserId(userId);
        }
    }
}
