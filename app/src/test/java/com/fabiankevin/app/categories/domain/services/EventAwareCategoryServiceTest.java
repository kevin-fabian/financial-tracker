package com.fabiankevin.app.categories.domain.services;

import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.domain.models.CategorySummary;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.CategoryEventPayload;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.household.Household;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.commands.CreateCategoryCommand;
import com.fabiankevin.app.services.commands.PatchCategoryCommand;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventAwareCategoryServiceTest {

    private final CategoryService delegate = mock(CategoryService.class);
    private final EventPublisher categoryEventPublisher = mock(EventPublisher.class);
    private final HouseholdRepository householdRepository = mock(HouseholdRepository.class);

    private final EventAwareCategoryService service = new EventAwareCategoryService(
            delegate, categoryEventPublisher, householdRepository
    );

    private Household makeHousehold(UUID userId) {
        return Household.builder()
                .id(UUID.randomUUID())
                .name("Test Household")
                .leaderId(userId)
                .members(List.of())
                .active(true)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .build();
    }

    private Category makeCategory(UUID userId, UUID categoryId) {
        return Category.builder()
                .id(categoryId)
                .name("Test Category")
                .type(TransactionType.EXPENSE)
                .userId(userId)
                .icon("📁")
                .active(true)
                .system(false)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .build();
    }

    private CategorySummary makeCategorySummary(UUID userId, UUID categoryId) {
        return CategorySummary.builder()
                .category(makeCategory(userId, categoryId))
                .totalAmount(500.0)
                .percentage(25.0)
                .totalTransactions(10)
                .build();
    }

    @Nested
    class CreateCategory {

        @Test
        void givenNewCategory_shouldDelegateAndPublishAddedEvent() {
            UUID userId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            CreateCategoryCommand command = CreateCategoryCommand.builder()
                    .id(categoryId)
                    .userId(userId)
                    .name("Test Category")
                    .type(TransactionType.EXPENSE)
                    .icon("📁")
                    .build();

            Category created = makeCategory(userId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.createCategory(command)).thenReturn(created);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.of(household));

            Category result = service.createCategory(command);

            assertThat(result).isSameAs(created);
            ArgumentCaptor<CategoryEventPayload> captor = ArgumentCaptor.forClass(CategoryEventPayload.class);
            verify(categoryEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            CategoryEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.CATEGORY_ADDED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload().category()).isSameAs(created);
        }

        @Test
        void givenCategoryCreationWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            CreateCategoryCommand command = CreateCategoryCommand.builder()
                    .id(categoryId)
                    .userId(userId)
                    .name("Test Category")
                    .type(TransactionType.EXPENSE)
                    .icon("📁")
                    .build();

            Category created = makeCategory(userId, categoryId);

            when(delegate.createCategory(command)).thenReturn(created);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.empty());

            Category result = service.createCategory(command);

            assertThat(result).isSameAs(created);
            verify(categoryEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class PatchCategory {

        @Test
        void givenExistingCategory_shouldDelegateAndPublishUpdatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            PatchCategoryCommand command = PatchCategoryCommand.builder()
                    .id(categoryId)
                    .userId(userId)
                    .name("Updated Category")
                    .type(TransactionType.INCOME)
                    .icon("📂")
                    .build();

            CategorySummary expected = makeCategorySummary(userId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.patchCategory(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.of(household));

            CategorySummary result = service.patchCategory(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<CategoryEventPayload> captor = ArgumentCaptor.forClass(CategoryEventPayload.class);
            verify(categoryEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            CategoryEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.CATEGORY_UPDATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenPatchCategoryWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            PatchCategoryCommand command = PatchCategoryCommand.builder()
                    .id(categoryId)
                    .userId(userId)
                    .name("Updated Category")
                    .type(TransactionType.INCOME)
                    .icon("📂")
                    .build();

            CategorySummary expected = makeCategorySummary(userId, categoryId);

            when(delegate.patchCategory(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.empty());

            CategorySummary result = service.patchCategory(command);

            assertThat(result).isSameAs(expected);
            verify(categoryEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteCategoryById {

        @Test
        void givenExistingCategory_shouldDelegateAndPublishDeletedEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            CategorySummary existing = makeCategorySummary(userId, id);
            Household household = makeHousehold(userId);

            when(delegate.getCategoryById(id, userId)).thenReturn(existing);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.of(household));

            service.deleteCategoryById(id, userId);

            verify(delegate, times(1)).getCategoryById(id, userId);
            verify(delegate, times(1)).deleteCategoryById(id, userId);
            ArgumentCaptor<CategoryEventPayload> captor = ArgumentCaptor.forClass(CategoryEventPayload.class);
            verify(categoryEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            CategoryEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.CATEGORY_DELETED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(existing);
        }

        @Test
        void givenDeleteWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            CategorySummary existing = makeCategorySummary(userId, id);

            when(delegate.getCategoryById(id, userId)).thenReturn(existing);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.empty());

            service.deleteCategoryById(id, userId);

            verify(delegate, times(1)).getCategoryById(id, userId);
            verify(delegate, times(1)).deleteCategoryById(id, userId);
            verify(categoryEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DelegationOnly {

        @Test
        void givenBatchCommands_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            List<CreateCategoryCommand> commands = List.of(
                    CreateCategoryCommand.builder()
                            .userId(userId)
                            .name("Batch Category")
                            .type(TransactionType.EXPENSE)
                            .build()
            );

            service.createCategories(commands, userId);

            verify(delegate, times(1)).createCategories(commands, userId);
            verify(categoryEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenDisableCategory_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID categoryId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            service.disableCategory(categoryId, userId);

            verify(delegate, times(1)).disableCategory(categoryId, userId);
            verify(categoryEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenDeleteAllByUserId_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();

            service.deleteAllByUserId(userId);

            verify(delegate, times(1)).deleteAllByUserId(userId);
            verify(categoryEventPublisher, never()).publish(any(), any());
        }
    }
}
