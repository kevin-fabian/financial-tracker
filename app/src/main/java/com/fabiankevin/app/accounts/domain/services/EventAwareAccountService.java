package com.fabiankevin.app.accounts.domain.services;

import com.fabiankevin.app.accounts.domain.models.AccountSummary;
import com.fabiankevin.app.accounts.domain.services.commands.CreateAccountCommand;
import com.fabiankevin.app.accounts.domain.services.commands.PatchAccountCommand;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.AccountEventPayload;
import com.fabiankevin.app.models.Page;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.queries.PageQuery;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class EventAwareAccountService implements AccountService {
    private final AccountService delegate;
    private final EventPublisher accountEventPublisher;
    private final HouseholdRepository householdRepository;

    public EventAwareAccountService(
            @Qualifier("syncChangeAwareAccountService")
            AccountService delegate,
            EventPublisher accountEventPublisher,
            HouseholdRepository householdRepository) {
        this.delegate = delegate;
        this.accountEventPublisher = accountEventPublisher;
        this.householdRepository = householdRepository;
    }

    @Override
    public void createBatchAccounts(List<CreateAccountCommand> commands, UUID userId) {
        delegate.createBatchAccounts(commands, userId);
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        delegate.deleteAllByUserId(userId);
    }

    @Override
    public void disableAccount(UUID id, UUID userId) {
        delegate.disableAccount(id, userId);
    }

    @Override
    @Transactional
    public AccountSummary createAccount(CreateAccountCommand command) {
        AccountSummary result = delegate.createAccount(command);
        publishEvent(result, EventAction.ACCOUNT_ADDED, command.userId());
        return result;
    }

    @Override
    public AccountSummary getAccountById(UUID id, UUID userId) {
        return delegate.getAccountById(id, userId);
    }

    @Override
    public Page<AccountSummary> getAccountSummariesByPageQuery(PageQuery query, UUID userId, LocalDate monthStart, LocalDate monthEnd) {
        return delegate.getAccountSummariesByPageQuery(query, userId, monthStart, monthEnd);
    }

    @Override
    @Transactional
    public AccountSummary patchAccount(PatchAccountCommand command) {
        AccountSummary result = delegate.patchAccount(command);
        publishEvent(result, EventAction.ACCOUNT_UPDATED, command.userId());
        return result;
    }

    @Override
    @Transactional
    public void deleteAccountById(UUID id, UUID userId) {
        AccountSummary existing = delegate.getAccountById(id, userId);
        delegate.deleteAccountById(id, userId);
        publishEvent(existing, EventAction.ACCOUNT_DELETED, userId);
    }

    private void publishEvent(AccountSummary summary, EventAction action, UUID userId) {
        householdRepository.findByUserId(userId).ifPresent(household ->
                accountEventPublisher.publish(household.id(), new AccountEventPayload(
                        action,
                        userId.toString(),
                        summary
                ))
        );
    }
}
