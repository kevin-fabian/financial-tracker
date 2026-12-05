package com.fabiankevin.app.models.recurring_transactions;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.categories.domain.models.Category;
import lombok.Builder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Builder(toBuilder = true)
public record RecurringTransaction(
        UUID id,
        UUID updatedById,
        UUID addedById,
        String description,
        double amount,
        boolean variableAmount,
        Category category,
        Account account,
        int dayOfMonth,
        LocalDate nextOccurrenceDate,
        LocalDate endDate,
        RecurringTransactionStatus status,
        Instant createdAt,
        Instant updatedAt
) {
}
