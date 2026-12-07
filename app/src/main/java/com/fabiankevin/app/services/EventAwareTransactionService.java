package com.fabiankevin.app.services;

import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.TransactionEventPayload;
import com.fabiankevin.app.models.Page;
import com.fabiankevin.app.models.SummarySeries;
import com.fabiankevin.app.models.Transaction;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.commands.AddTransactionCommand;
import com.fabiankevin.app.services.commands.PatchTransactionCommand;
import com.fabiankevin.app.services.queries.PageQuery;
import com.fabiankevin.app.services.queries.SummaryQuery;
import com.fabiankevin.app.transactions.web.dtos.TransactionResponse;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EventAwareTransactionService implements TransactionService {
    private final TransactionService delegate;
    private final EventPublisher transactionEventPublisher;
    private final HouseholdRepository householdRepository;

    public EventAwareTransactionService(
            @Qualifier("syncChangeAwareTransactionService")
            TransactionService delegate,
            EventPublisher transactionEventPublisher,
            HouseholdRepository householdRepository) {
        this.delegate = delegate;
        this.transactionEventPublisher = transactionEventPublisher;
        this.householdRepository = householdRepository;
    }

    @Override
    public void addTransactions(final List<AddTransactionCommand> commands) {
        delegate.addTransactions(commands);
    }

    @Override
    public int deleteAllByUserId(final UUID userId) {
        return delegate.deleteAllByUserId(userId);
    }

    @Override
    @Transactional
    public Transaction addTransaction(final AddTransactionCommand command) {
        final Transaction result = delegate.addTransaction(command);
        publishEvent(result, EventAction.TRANSACTION_ADDED, command.userId());
        return result;
    }

    @Override
    public TransactionResponse getTransactionById(final UUID id, final UUID userId) {
        return delegate.getTransactionById(id, userId);
    }

    @Override
    public SummarySeries getSummary(final SummaryQuery query) {
        return delegate.getSummary(query);
    }

    @Override
    public Page<Transaction> getTransactionsByPageQuery(final PageQuery query, final UUID userId,
            final TransactionType type) {
        return delegate.getTransactionsByPageQuery(query, userId, type);
    }

    @Override
    @Transactional
    public Transaction patchTransaction(final PatchTransactionCommand command) {
        final Transaction result = delegate.patchTransaction(command);
        publishEvent(result, EventAction.TRANSACTION_UPDATED, command.userId());
        return result;
    }

    @Override
    @Transactional
    public Transaction deleteTransaction(final UUID transactionId, final UUID userId) {
        final Transaction result = delegate.deleteTransaction(transactionId, userId);
        publishEvent(result, EventAction.TRANSACTION_DELETED, userId);
        return result;
    }

    private void publishEvent(Transaction transaction, EventAction action, UUID userId) {
        householdRepository.findByUserId(userId).ifPresent(household ->
                transactionEventPublisher.publish(household.id(), new TransactionEventPayload(
                        action,
                        userId.toString(),
                        transaction
                ))
        );
    }
}
