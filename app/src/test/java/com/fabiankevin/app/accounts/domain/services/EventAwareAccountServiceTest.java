package com.fabiankevin.app.accounts.domain.services;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.domain.models.AccountSummary;
import com.fabiankevin.app.accounts.domain.models.AccountType;
import com.fabiankevin.app.accounts.domain.services.commands.CreateAccountCommand;
import com.fabiankevin.app.accounts.domain.services.commands.PatchAccountCommand;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.AccountEventPayload;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.household.Household;
import com.fabiankevin.app.persistence.HouseholdRepository;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Currency;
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

class EventAwareAccountServiceTest {

    private final AccountService delegate = mock(AccountService.class);
    private final EventPublisher accountEventPublisher = mock(EventPublisher.class);
    private final HouseholdRepository householdRepository = mock(HouseholdRepository.class);

    private final EventAwareAccountService service = new EventAwareAccountService(
            delegate, accountEventPublisher, householdRepository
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

    private Account makeAccount(UUID userId, UUID accountId) {
        return Account.builder()
                .id(accountId)
                .name("Test Account")
                .currency(Currency.getInstance("PHP"))
                .type(AccountType.BANK_ACCOUNT)
                .active(true)
                .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
                .updatedAt(Instant.parse("2025-01-01T00:00:00Z"))
                .user(User.builder().id(userId).firstName("John").lastName("Doe").build())
                .build();
    }

    private AccountSummary makeAccountSummary(UUID userId, UUID accountId) {
        return AccountSummary.builder()
                .account(makeAccount(userId, accountId))
                .totalBalance(1000.0)
                .totalTransactions(5)
                .build();
    }

    @Nested
    class CreateAccount {

        @Test
        void givenNewAccount_shouldDelegateAndPublishAddedEvent() {
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            CreateAccountCommand command = CreateAccountCommand.builder()
                    .id(accountId)
                    .userId(userId)
                    .name("Test Account")
                    .currency(Currency.getInstance("PHP"))
                    .type(AccountType.BANK_ACCOUNT)
                    .build();

            AccountSummary expected = makeAccountSummary(userId, accountId);
            Household household = makeHousehold(userId);

            when(delegate.createAccount(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.of(household));

            AccountSummary result = service.createAccount(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<AccountEventPayload> captor = ArgumentCaptor.forClass(AccountEventPayload.class);
            verify(accountEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            AccountEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.ACCOUNT_ADDED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenAccountCreationWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            CreateAccountCommand command = CreateAccountCommand.builder()
                    .id(accountId)
                    .userId(userId)
                    .name("Test Account")
                    .currency(Currency.getInstance("PHP"))
                    .type(AccountType.BANK_ACCOUNT)
                    .build();

            AccountSummary expected = makeAccountSummary(userId, accountId);

            when(delegate.createAccount(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.empty());

            AccountSummary result = service.createAccount(command);

            assertThat(result).isSameAs(expected);
            verify(accountEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class PatchAccount {

        @Test
        void givenExistingAccount_shouldDelegateAndPublishUpdatedEvent() {
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            PatchAccountCommand command = PatchAccountCommand.builder()
                    .id(accountId)
                    .userId(userId)
                    .name("Updated Account")
                    .currency(Currency.getInstance("USD"))
                    .type(AccountType.CREDIT_CARD)
                    .build();

            AccountSummary expected = makeAccountSummary(userId, accountId);
            Household household = makeHousehold(userId);

            when(delegate.patchAccount(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.of(household));

            AccountSummary result = service.patchAccount(command);

            assertThat(result).isSameAs(expected);
            ArgumentCaptor<AccountEventPayload> captor = ArgumentCaptor.forClass(AccountEventPayload.class);
            verify(accountEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            AccountEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.ACCOUNT_UPDATED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(expected);
        }

        @Test
        void givenPatchAccountWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            UUID accountId = UUID.randomUUID();
            PatchAccountCommand command = PatchAccountCommand.builder()
                    .id(accountId)
                    .userId(userId)
                    .name("Updated Account")
                    .currency(Currency.getInstance("USD"))
                    .type(AccountType.CREDIT_CARD)
                    .build();

            AccountSummary expected = makeAccountSummary(userId, accountId);

            when(delegate.patchAccount(command)).thenReturn(expected);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.empty());

            AccountSummary result = service.patchAccount(command);

            assertThat(result).isSameAs(expected);
            verify(accountEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DeleteAccountById {

        @Test
        void givenExistingAccount_shouldDelegateAndPublishDeletedEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            AccountSummary existing = makeAccountSummary(userId, id);
            Household household = makeHousehold(userId);

            when(delegate.getAccountById(id, userId)).thenReturn(existing);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.of(household));

            service.deleteAccountById(id, userId);

            verify(delegate, times(1)).getAccountById(id, userId);
            verify(delegate, times(1)).deleteAccountById(id, userId);
            ArgumentCaptor<AccountEventPayload> captor = ArgumentCaptor.forClass(AccountEventPayload.class);
            verify(accountEventPublisher, times(1)).publish(any(UUID.class), captor.capture());
            AccountEventPayload payload = captor.getValue();
            assertThat(payload.action()).isEqualTo(EventAction.ACCOUNT_DELETED);
            assertThat(payload.userId()).isEqualTo(userId.toString());
            assertThat(payload.payload()).isSameAs(existing);
        }

        @Test
        void givenDeleteWithNoHousehold_shouldDelegateWithoutPublishingEvent() {
            UUID id = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            AccountSummary existing = makeAccountSummary(userId, id);

            when(delegate.getAccountById(id, userId)).thenReturn(existing);
            when(householdRepository.findByUserId(userId)).thenReturn(Optional.empty());

            service.deleteAccountById(id, userId);

            verify(delegate, times(1)).getAccountById(id, userId);
            verify(delegate, times(1)).deleteAccountById(id, userId);
            verify(accountEventPublisher, never()).publish(any(), any());
        }
    }

    @Nested
    class DelegationOnly {

        @Test
        void givenBatchCommands_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();
            List<CreateAccountCommand> commands = List.of(
                    CreateAccountCommand.builder()
                            .userId(userId)
                            .name("Account 1")
                            .currency(Currency.getInstance("PHP"))
                            .type(AccountType.BANK_ACCOUNT)
                            .build()
            );

            service.createBatchAccounts(commands, userId);

            verify(delegate, times(1)).createBatchAccounts(commands, userId);
            verify(accountEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenDisableAccount_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID accountId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            service.disableAccount(accountId, userId);

            verify(delegate, times(1)).disableAccount(accountId, userId);
            verify(accountEventPublisher, never()).publish(any(), any());
        }

        @Test
        void givenDeleteAllByUserId_shouldDelegateOnlyWithoutPublishingEvent() {
            UUID userId = UUID.randomUUID();

            service.deleteAllByUserId(userId);

            verify(delegate, times(1)).deleteAllByUserId(userId);
            verify(accountEventPublisher, never()).publish(any(), any());
        }
    }
}
