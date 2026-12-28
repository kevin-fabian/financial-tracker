package com.fabiankevin.app.models.recurring_transactions;

import lombok.Builder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Builder
public record RecurringTransactionSyncPayload(
        UUID id,
        UUID addedByUserId,
        UUID updatedByUserId,
        UUID accountId,
        UUID categoryId,
        String description,
        double amount,
        boolean variableAmount,
        int dayOfMonth,
        LocalDate nextOccurrenceDate,
        LocalDate endDate,
        RecurringTransactionStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public static RecurringTransactionSyncPayload from(RecurringTransaction recurringTransaction) {
        return RecurringTransactionSyncPayload.builder()
                .id(recurringTransaction.id())
                .addedByUserId(recurringTransaction.addedById())
                .updatedByUserId(recurringTransaction.updatedById())
                .accountId(recurringTransaction.account().id())
                .categoryId(recurringTransaction.category().id())
                .description(recurringTransaction.description())
                .amount(recurringTransaction.amount())
                .variableAmount(recurringTransaction.variableAmount())
                .dayOfMonth(recurringTransaction.dayOfMonth())
                .nextOccurrenceDate(recurringTransaction.nextOccurrenceDate())
                .endDate(recurringTransaction.endDate())
                .status(recurringTransaction.status())
                .createdAt(recurringTransaction.createdAt())
                .updatedAt(recurringTransaction.updatedAt())
                .build();
    }
}