package com.fabiankevin.app.services;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.domain.models.AccountType;
import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.RecurringTransactionEventPayload;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.household.Household;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionStatus;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionSummary;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.recurring_transactions.commands.CreateRecurringTransactionCommand;
import com.fabiankevin.app.services.recurring_transactions.commands.UpdateRecurringTransactionCommand;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventAwareRecurringTransactionServiceTest {

    private final RecurringTransactionService delegate = mock(RecurringTransactionService.class);
    private final EventPublisher recurringTransactionEventPublisher = mock(EventPublisher.class);
    private final HouseholdRepository householdRepository = mock(HouseholdRepository.class);

    private final EventAwareRecurringTransactionService service = new EventAwareRecurringTransactionService(
            delegate, recurringTransactionEventPublisher, householdRepository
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

    private RecurringTransactionSummary makeRecurringSummary(UUID userId, UUID recurringId, UUID accountId, UUID categoryId) {
        Account account = Account.builder()
                .id(accountId)
                .name("BDO")
                .currency(Currency.getInstance("PHP"))
                .type(AccountType.BANK_ACCOUNT)
                .active(true)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .user(User.builder().id(userId).firstName("John").lastName("Doe").build())
                .build();

        Category category = Category.builder()
                .id(categoryId)
                .name("Entertainment")
                .type(TransactionType.EXPENSE)
                .userId(userId)
                .active(true)
                .system(false)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .build();

        RecurringTransaction rt = RecurringTransaction.builder()
                .id(recurringId)
                .updatedById(userId)
                .addedById(userId)
                .description("Netflix")
                .amount(15.99)
                .variableAmount(false)
                .category(category)
                .account(account)
                .dayOfMonth(1)
                .nextOccurrenceDate(LocalDate.of(2025, 2, 1))
                .endDate(null)
                .status(RecurringTransactionStatus.ACTIVE)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .build();

        return RecurringTransactionSummary.builder()
                .recurringTransaction(rt)
                .updatedBy(User.builder().id(userId).firstName("John").lastName("Doe").build())
                .build();
    }

    @Nested
    class Create {

        @Test
        void givenNewRecurringTransaction_shouldDelegateAndPublishCreatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID recurringId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            CreateRecurringTransactionCommand command = CreateRecurringTransactionCommand.builder()
                    .userId(userId)
                    .description("Netflix")
                    .amount(15.99)
                    .variableAmount(false)
                    .categoryId(categoryId)
                    .accountId(accountId)
                    .noEndDate(true)
                    .dayOfMonth(1)
                    .durationMonths(0)
                    .build();

            RecurringTransactionSummary expected = makeRecurringSummary(userId, recurringId, accountId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.create(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            RecurringTransactionSummary result = service.create(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<RecurringTransactionEventPayload> captor = ArgumentCaptor.forClass(RecurringTransactionEventPayload.class);
            verify(recurringTransactionEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            RecurringTransactionEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.RECURRING_TRANSACTION_CREATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenCreationWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            CreateRecurringTransactionCommand command = CreateRecurringTransactionCommand.builder()
                    .userId(userId)
                    .description("Spotify")
                    .amount(9.99)
                    .variableAmount(false)
                    .categoryId(categoryId)
                    .accountId(accountId)
                    .noEndDate(true)
                    .dayOfMonth(15)
                    .durationMonths(0)
                    .build();

            RecurringTransactionSummary expected = makeRecurringSummary(userId, UUID.randomUUID(), accountId, categoryId);

            when(delegate.create(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            RecurringTransactionSummary result = service.create(command);

            assertThat(result).isSameAs(expected);
            verify(recurringTransactionEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class UpdateRecurringTransaction {

        @Test
        void givenExistingRecurringTransaction_shouldDelegateAndPublishUpdatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID recurringId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            UpdateRecurringTransactionCommand command = UpdateRecurringTransactionCommand.builder()
                    .userId(userId)
                    .id(recurringId)
                    .description("Netflix Premium")
                    .amount(19.99)
                    .variableAmount(false)
                    .categoryId(categoryId)
                    .accountId(accountId)
                    .noEndDate(true)
                    .dayOfMonth(1)
                    .durationMonths(0)
                    .build();

            RecurringTransactionSummary expected = makeRecurringSummary(userId, recurringId, accountId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.updateRecurringTransaction(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            RecurringTransactionSummary result = service.updateRecurringTransaction(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<RecurringTransactionEventPayload> captor = ArgumentCaptor.forClass(RecurringTransactionEventPayload.class);
            verify(recurringTransactionEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            RecurringTransactionEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.RECURRING_TRANSACTION_UPDATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenUpdateWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID recurringId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            UpdateRecurringTransactionCommand command = UpdateRecurringTransactionCommand.builder()
                    .userId(userId)
                    .id(recurringId)
                    .description("Spotify Family")
                    .amount(9.99)
                    .variableAmount(false)
                    .categoryId(categoryId)
                    .accountId(accountId)
                    .noEndDate(true)
                    .dayOfMonth(20)
                    .durationMonths(0)
                    .build();

            RecurringTransactionSummary expected = makeRecurringSummary(userId, recurringId, accountId, categoryId);

            when(delegate.updateRecurringTransaction(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            RecurringTransactionSummary result = service.updateRecurringTransaction(command);

            assertThat(result).isSameAs(expected);
            verify(recurringTransactionEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteRecurringTransactionById {

        @Test
        void givenExistingRecurringTransaction_shouldDelegateAndPublishDeletedEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();

            RecurringTransactionSummary existing = makeRecurringSummary(userId, id, accountId, categoryId);
            RecurringTransaction deletedRecurringTransaction = existing.recurringTransaction();
            Household household = makeHousehold(userId);

            when(delegate.deleteRecurringTransactionById(id, userId)).thenReturn(deletedRecurringTransaction);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            RecurringTransaction result = service.deleteRecurringTransactionById(id, userId);

            assertThat(result).isSameAs(deletedRecurringTransaction);
            verify(delegate, times(1)).deleteRecurringTransactionById(id, userId);
            verify(delegate, never()).getRecurringTransactionsByUserId(any());
            ArgumentCaptor<RecurringTransactionEventPayload> captor = ArgumentCaptor.forClass(RecurringTransactionEventPayload.class);
            verify(recurringTransactionEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            RecurringTransactionEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.RECURRING_TRANSACTION_DELETED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload().recurringTransaction()).isEqualTo(deletedRecurringTransaction);
        }

        @Test
        void givenDeleteWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();

            RecurringTransactionSummary existing = makeRecurringSummary(userId, id, accountId, categoryId);
            RecurringTransaction deletedRecurringTransaction = existing.recurringTransaction();

            when(delegate.deleteRecurringTransactionById(id, userId)).thenReturn(deletedRecurringTransaction);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            RecurringTransaction result = service.deleteRecurringTransactionById(id, userId);

            assertThat(result).isSameAs(deletedRecurringTransaction);
            verify(delegate, times(1)).deleteRecurringTransactionById(id, userId);
            verify(delegate, never()).getRecurringTransactionsByUserId(any());
            verify(recurringTransactionEventPublisher, never()).publish(any(), any());
        }
    }
}
