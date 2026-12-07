package com.fabiankevin.app.services;

import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.BudgetEventPayload;
import com.fabiankevin.app.models.budgets.Budget;
import com.fabiankevin.app.models.budgets.BudgetSummary;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.commands.budgets.CreateBudgetCommand;
import com.fabiankevin.app.services.commands.budgets.PatchBudgetCommand;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EventAwareBudgetService implements BudgetService {
    private final BudgetService delegate;
    private final EventPublisher budgetEventPublisher;
    private final HouseholdRepository householdRepository;

    public EventAwareBudgetService(
            @Qualifier("syncChangeAwareBudgetService")
            BudgetService delegate,
            EventPublisher budgetEventPublisher,
            HouseholdRepository householdRepository) {
        this.delegate = delegate;
        this.budgetEventPublisher = budgetEventPublisher;
        this.householdRepository = householdRepository;
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        delegate.deleteAllByUserId(userId);
    }

    @Override
    @Transactional
    public BudgetSummary createBudget(CreateBudgetCommand command) {
        BudgetSummary result = delegate.createBudget(command);
        publishEvent(result, EventAction.BUDGET_CREATED, command.userId());
        return result;
    }

    @Override
    public List<BudgetSummary> getBudgetsByUserId(UUID userId) {
        return delegate.getBudgetsByUserId(userId);
    }

    @Override
    @Transactional
    public BudgetSummary patchBudget(PatchBudgetCommand command) {
        BudgetSummary result = delegate.patchBudget(command);
        publishEvent(result, EventAction.BUDGET_UPDATED, command.userId());
        return result;
    }

    @Override
    @Transactional
    public Budget deleteBudgetById(UUID id, UUID userId) {
        Budget deletedBudget = delegate.deleteBudgetById(id, userId);
        publishBudgetEvent(deletedBudget, userId);
        return deletedBudget;
    }

    @Override
    public BudgetSummary getBudgetSummaryByIdAndUserId(UUID id, UUID userId) {
        return delegate.getBudgetSummaryByIdAndUserId(id, userId);
    }

    private void publishEvent(BudgetSummary summary, EventAction action, UUID userId) {
        householdRepository.findByUserId(userId).ifPresent(household ->
                budgetEventPublisher.publish(household.id(), new BudgetEventPayload(
                        action,
                        userId.toString(),
                        summary
                ))
        );
    }

    private void publishBudgetEvent(Budget budget, UUID userId) {
        householdRepository.findByUserId(userId).ifPresent(household ->
                budgetEventPublisher.publish(household.id(), new BudgetEventPayload(
                        EventAction.BUDGET_DELETED,
                        userId.toString(),
                        BudgetSummary.builder().budget(budget).build()
                ))
        );
    }
}
