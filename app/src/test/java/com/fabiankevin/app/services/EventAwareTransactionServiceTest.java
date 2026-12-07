package com.fabiankevin.app.services;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.domain.models.AccountType;
import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.TransactionEventPayload;
import com.fabiankevin.app.models.Transaction;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.household.Household;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.commands.AddTransactionCommand;
import com.fabiankevin.app.services.commands.PatchTransactionCommand;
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

class EventAwareTransactionServiceTest {

    private final TransactionService delegate = mock(TransactionService.class);
    private final EventPublisher transactionEventPublisher = mock(EventPublisher.class);
    private final HouseholdRepository householdRepository = mock(HouseholdRepository.class);

    private final EventAwareTransactionService service = new EventAwareTransactionService(
            delegate, transactionEventPublisher, householdRepository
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

    private Transaction makeTransaction(UUID userId, UUID transactionId, UUID accountId, UUID categoryId) {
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

        return Transaction.builder()
                .id(transactionId)
                .category(category)
                .account(account)
                .description("Coffee")
                .amount(5.99)
                .type(TransactionType.EXPENSE)
                .transactionDate(LocalDate.now())
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .addedBy(User.builder().id(userId).firstName("John").lastName("Doe").build())
                .updatedBy(User.builder().id(userId).firstName("John").lastName("Doe").build())
                .build();
    }

    @Nested
    class AddTransaction {

        @Test
        void givenNewTransaction_shouldDelegateAndPublishAddedEvent() {
            UUID userId = UUID.randomUUID();
            UUID transactionId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            AddTransactionCommand command = AddTransactionCommand.builder()
                    .id(transactionId)
                    .userId(userId)
                    .description("Coffee")
                    .amount(5.99)
                    .transactionDate(LocalDate.now())
                    .categoryId(categoryId)
                    .accountId(accountId)
                    .build();

            Transaction expected = makeTransaction(userId, transactionId, accountId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.addTransaction(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            Transaction result = service.addTransaction(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<TransactionEventPayload> captor = ArgumentCaptor.forClass(TransactionEventPayload.class);
            verify(transactionEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            TransactionEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.TRANSACTION_ADDED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.data()).isSameAs(expected);
        }

        @Test
        void givenAddTransactionWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID transactionId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            AddTransactionCommand command = AddTransactionCommand.builder()
                    .id(transactionId)
                    .userId(userId)
                    .description("Tea")
                    .amount(3.99)
                    .transactionDate(LocalDate.now())
                    .categoryId(categoryId)
                    .accountId(accountId)
                    .build();

            Transaction expected = makeTransaction(userId, transactionId, accountId, categoryId);

            when(delegate.addTransaction(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            Transaction result = service.addTransaction(command);

            assertThat(result).isSameAs(expected);
            verify(transactionEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class PatchTransaction {

        @Test
        void givenExistingTransaction_shouldDelegateAndPublishUpdatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID transactionId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            PatchTransactionCommand command = PatchTransactionCommand.builder()
                    .id(transactionId)
                    .userId(userId)
                    .description("Updated Coffee")
                    .amount(7.99)
                    .build();

            Transaction expected = makeTransaction(userId, transactionId, accountId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.patchTransaction(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            Transaction result = service.patchTransaction(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<TransactionEventPayload> captor = ArgumentCaptor.forClass(TransactionEventPayload.class);
            verify(transactionEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            TransactionEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.TRANSACTION_UPDATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.data()).isSameAs(expected);
        }

        @Test
        void givenPatchTransactionWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID transactionId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();
            PatchTransactionCommand command = PatchTransactionCommand.builder()
                    .id(transactionId)
                    .userId(userId)
                    .description("Updated Tea")
                    .amount(4.99)
                    .build();

            Transaction expected = makeTransaction(userId, transactionId, accountId, categoryId);

            when(delegate.patchTransaction(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            Transaction result = service.patchTransaction(command);

            assertThat(result).isSameAs(expected);
            verify(transactionEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteTransaction {

        @Test
        void givenExistingTransaction_shouldDelegateAndPublishDeletedEvent() {
            UUID transactionId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();

            Transaction expected = makeTransaction(userId, transactionId, accountId, categoryId);
            Household household = makeHousehold(userId);

            when(delegate.deleteTransaction(transactionId, userId)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.of(household));

            Transaction result = service.deleteTransaction(transactionId, userId);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<TransactionEventPayload> captor = ArgumentCaptor.forClass(TransactionEventPayload.class);
            verify(transactionEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            TransactionEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.TRANSACTION_DELETED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.data()).isSameAs(expected);
        }

        @Test
        void givenDeleteTransactionWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID transactionId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            UUID categoryId = UUID.randomUUID();

            Transaction expected = makeTransaction(userId, transactionId, accountId, categoryId);

            when(delegate.deleteTransaction(transactionId, userId)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(java.util.Optional.empty());

            Transaction result = service.deleteTransaction(transactionId, userId);

            assertThat(result).isSameAs(expected);
            verify(transactionEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class AddTransactions {

        @Test
        void givenBatchCommands_shouldDelegateOnly() {
            UUID userId = UUID.randomUUID();
            List<AddTransactionCommand> commands = List.of(
                    AddTransactionCommand.builder()
                            .userId(userId)
                            .description("Batch 1")
                            .amount(10.0)
                            .transactionDate(LocalDate.now())
                            .categoryId(UUID.randomUUID())
                            .accountId(UUID.randomUUID())
                            .build()
            );

            service.addTransactions(commands);

            verify(delegate, times(1)).addTransactions(commands);
            verify(transactionEventPublisher, never()).publish(any(), any());
        }
    }
}
