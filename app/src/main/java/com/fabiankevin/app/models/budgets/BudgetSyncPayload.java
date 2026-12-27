package com.fabiankevin.app.models.budgets;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder
public record BudgetSyncPayload(
        UUID id,
        UUID userId,
        UUID categoryId,
        BudgetPeriod period,
        double allocated,
        Instant createdAt,
        Instant updatedAt) {

    public static BudgetSyncPayload from(Budget budget) {
        return BudgetSyncPayload.builder()
                .id(budget.id())
                .userId(budget.user().id())
                .categoryId(budget.category().id())
                .period(budget.period())
                .allocated(budget.allocated())
                .createdAt(budget.createdAt())
                .updatedAt(budget.updatedAt())
                .build();
    }
}