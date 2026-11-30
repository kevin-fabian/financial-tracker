package com.fabiankevin.app.events.dtos;

import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionSummary;

public record RecurringTransactionEventPayload(
        EventAction action,
        String userId,
        RecurringTransactionSummary data
) implements EventPayload<RecurringTransactionSummary> {

    @Override
    public RecurringTransactionSummary payload() {
        return data;
    }
}
