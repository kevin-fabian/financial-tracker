package com.fabiankevin.app.services;

import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.RecurringTransactionEventPayload;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionSummary;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.recurring_transactions.commands.CreateRecurringTransactionCommand;
import com.fabiankevin.app.services.recurring_transactions.commands.UpdateRecurringTransactionCommand;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EventAwareRecurringTransactionService implements RecurringTransactionService {
    private final RecurringTransactionService delegate;
    private final EventPublisher recurringTransactionEventPublisher;
    private final HouseholdRepository householdRepository;

    public EventAwareRecurringTransactionService(
            @Qualifier("syncChangeAwareRecurringTransactionService")
            RecurringTransactionService delegate,
            EventPublisher recurringTransactionEventPublisher,
            HouseholdRepository householdRepository) {
        this.delegate = delegate;
        this.recurringTransactionEventPublisher = recurringTransactionEventPublisher;
        this.householdRepository = householdRepository;
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        delegate.deleteAllByUserId(userId);
    }

    @Override
    @Transactional
    public RecurringTransactionSummary create(CreateRecurringTransactionCommand command) {
        RecurringTransactionSummary result = delegate.create(command);
        publishEvent(result, EventAction.RECURRING_TRANSACTION_CREATED, command.userId());
        return result;
    }

    @Override
    public List<RecurringTransactionSummary> getRecurringTransactionsByUserId(UUID userId) {
        return delegate.getRecurringTransactionsByUserId(userId);
    }

    @Override
    @Transactional
    public RecurringTransaction deleteRecurringTransactionById(UUID id, UUID userId) {
        RecurringTransaction deletedRecurringTransaction = delegate.deleteRecurringTransactionById(id, userId);
        publishRecurringTransactionEvent(deletedRecurringTransaction, userId);
        return deletedRecurringTransaction;
    }

    @Override
    @Transactional
    public RecurringTransactionSummary updateRecurringTransaction(UpdateRecurringTransactionCommand command) {
        RecurringTransactionSummary result = delegate.updateRecurringTransaction(command);
        publishEvent(result, EventAction.RECURRING_TRANSACTION_UPDATED, command.userId());
        return result;
    }

    @Override
    public void processDueRecurringTransactions() {
        delegate.processDueRecurringTransactions();
    }

    private void publishEvent(RecurringTransactionSummary summary, EventAction action, UUID userId) {
        householdRepository.findByUserId(userId).ifPresent(household ->
                recurringTransactionEventPublisher.publish(household.id(), new RecurringTransactionEventPayload(
                        action,
                        userId.toString(),
                        summary
                ))
        );
    }

    private void publishRecurringTransactionEvent(RecurringTransaction recurringTransaction, UUID userId) {
        householdRepository.findByUserId(userId).ifPresent(household ->
                recurringTransactionEventPublisher.publish(household.id(), new RecurringTransactionEventPayload(
                        EventAction.RECURRING_TRANSACTION_DELETED,
                        userId.toString(),
                        RecurringTransactionSummary.builder().recurringTransaction(recurringTransaction).build()
                ))
        );
    }
}
