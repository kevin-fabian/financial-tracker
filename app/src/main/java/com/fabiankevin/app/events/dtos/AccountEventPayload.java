package com.fabiankevin.app.events.dtos;

import com.fabiankevin.app.accounts.domain.models.AccountSummary;
import com.fabiankevin.app.models.enums.EventAction;

public record AccountEventPayload(
        EventAction action,
        String userId,
        AccountSummary data
) implements EventPayload<AccountSummary> {

    @Override
    public AccountSummary payload() {
        return data;
    }
}
