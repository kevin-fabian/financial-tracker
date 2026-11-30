package com.fabiankevin.app.events.dtos;

import com.fabiankevin.app.models.budgets.BudgetSummary;
import com.fabiankevin.app.models.enums.EventAction;

public record BudgetEventPayload(
        EventAction action,
        String userId,
        BudgetSummary data
) implements EventPayload<BudgetSummary> {

    @Override
    public BudgetSummary payload() {
        return data;
    }
}
