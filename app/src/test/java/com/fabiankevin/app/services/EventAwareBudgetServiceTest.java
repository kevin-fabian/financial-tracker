package com.fabiankevin.app.services;

import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.BudgetEventPayload;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.budgets.Budget;
import com.fabiankevin.app.models.budgets.BudgetPeriod;
import com.fabiankevin.app.models.budgets.BudgetSummary;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.household.Household;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.commands.budgets.CreateBudgetCommand;
import com.fabiankevin.app.services.commands.budgets.PatchBudgetCommand;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventAwareBudgetServiceTest {

    private final BudgetService delegate = mock(BudgetService.class);
    private final EventPublisher budgetEventPublisher = mock(EventPublisher.class);
    private final HouseholdRepository householdRepository = mock(HouseholdRepository.class);

    private final EventAwareBudgetService service = new EventAwareBudgetService(
            delegate, budgetEventPublisher, householdRepository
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

    private BudgetSummary makeBudgetSummary(UUID userId, UUID budgetId, UUID categoryId) {
        Category category = Category.builder()
                .id(categoryId)
                .name("Food")
                .type(TransactionType.EXPENSE)
                .userId(userId)
                .active(true)
                .system(false)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .build();

        Budget budget = Budget.builder()
                .id(budgetId)
                .user(User.builder().id(userId).firstName("John").lastName("Doe").build())
                .updatedBy(User.builder().id(userId).firstName("John").lastName("Doe").build())
                .period(BudgetPeriod.MONTHLY)
                .category(category)
                .allocated(5000.0)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .build();

        return BudgetSummary.builder()
                .budget(budget)
                .spent(1200.50)
                .spentPercentage(24.01)
                .build();
    }

    @Nested
    class CreateBudget {

        @Test
        void givenNewBudget_shouldDelegateAndPublishCreatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID budgetId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            CreateBudgetCommand command = CreateBudgetCommand.builder()
                    .userId(userId)
                    .period(BudgetPeriod.MONTHLY)
                    .categoryId(categoryId)
                    .allocated(5000.0)
                    .build();

            BudgetSummary expected = makeBudgetSummary(userId, budgetId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.createBudget(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            BudgetSummary result = service.createBudget(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<BudgetEventPayload> captor = ArgumentCaptor.forClass(BudgetEventPayload.class);
            verify(budgetEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            BudgetEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.BUDGET_CREATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenBudgetCreationWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            CreateBudgetCommand command = CreateBudgetCommand.builder()
                    .userId(userId)
                    .period(BudgetPeriod.MONTHLY)
                    .categoryId(categoryId)
                    .allocated(5000.0)
                    .build();

            BudgetSummary expected = makeBudgetSummary(userId, UUID.randomUUID(), categoryId);

            when(delegate.createBudget(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            BudgetSummary result = service.createBudget(command);

            assertThat(result).isSameAs(expected);
            verify(budgetEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class PatchBudget {

        @Test
        void givenExistingBudget_shouldDelegateAndPublishUpdatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID budgetId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            PatchBudgetCommand command = PatchBudgetCommand.builder()
                    .id(budgetId)
                    .categoryId(categoryId)
                    .period(BudgetPeriod.MONTHLY)
                    .allocated(7500.0)
                    .userId(userId)
                    .build();

            BudgetSummary expected = makeBudgetSummary(userId, budgetId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.patchBudget(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            BudgetSummary result = service.patchBudget(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<BudgetEventPayload> captor = ArgumentCaptor.forClass(BudgetEventPayload.class);
            verify(budgetEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            BudgetEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.BUDGET_UPDATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenPatchWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID budgetId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            PatchBudgetCommand command = PatchBudgetCommand.builder()
                    .id(budgetId)
                    .categoryId(categoryId)
                    .period(BudgetPeriod.MONTHLY)
                    .allocated(7500.0)
                    .userId(userId)
                    .build();

            BudgetSummary expected = makeBudgetSummary(userId, budgetId, categoryId);

            when(delegate.patchBudget(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            BudgetSummary result = service.patchBudget(command);

            assertThat(result).isSameAs(expected);
            verify(budgetEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteBudgetById {

        @Test
        void givenExistingBudget_shouldDelegateAndPublishDeletedEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();

            BudgetSummary existing = makeBudgetSummary(userId, id, categoryId);
            Budget deletedBudget = existing.budget();
            Household household = makeHousehold(userId);

            when(delegate.deleteBudgetById(id, userId)).thenReturn(deletedBudget);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            Budget result = service.deleteBudgetById(id, userId);

            assertThat(result).isSameAs(deletedBudget);
            verify(delegate, times(1)).deleteBudgetById(id, userId);
            verify(delegate, never()).getBudgetSummaryByIdAndUserId(any(), any());
            ArgumentCaptor<BudgetEventPayload> captor = ArgumentCaptor.forClass(BudgetEventPayload.class);
            verify(budgetEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            BudgetEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.BUDGET_DELETED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload().budget()).isEqualTo(deletedBudget);
        }

        @Test
        void givenDeleteWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();

            BudgetSummary existing = makeBudgetSummary(userId, id, categoryId);
            Budget deletedBudget = existing.budget();

            when(delegate.deleteBudgetById(id, userId)).thenReturn(deletedBudget);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            Budget result = service.deleteBudgetById(id, userId);

            assertThat(result).isSameAs(deletedBudget);
            verify(delegate, times(1)).deleteBudgetById(id, userId);
            verify(delegate, never()).getBudgetSummaryByIdAndUserId(any(), any());
            verify(budgetEventPublisher, never()).publish(any(), any());
        }
    }
}
