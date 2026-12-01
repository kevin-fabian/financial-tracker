package com.fabiankevin.app.events.dtos;

import com.fabiankevin.app.categories.domain.models.CategorySummary;
import com.fabiankevin.app.models.enums.EventAction;

public record CategoryEventPayload(
        EventAction action,
        String userId,
        CategorySummary data
) implements EventPayload<CategorySummary> {

    @Override
    public CategorySummary payload() {
        return data;
    }
}
