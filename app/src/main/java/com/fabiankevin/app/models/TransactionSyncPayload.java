package com.fabiankevin.app.models;

import com.fabiankevin.app.models.enums.TransactionType;
import lombok.Builder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Builder
public record TransactionSyncPayload(
        UUID id,
        UUID addedByUserId,
        UUID updatedByUserId,
        UUID accountId,
        UUID categoryId,
        TransactionType type,
        double amount,
        String description,
        LocalDate transactionDate,
        UUID recurringTransactionId,
        Instant createdAt,
        Instant updatedAt) {

    public static TransactionSyncPayload from(Transaction transaction) {
        return TransactionSyncPayload.builder()
                .id(transaction.id())
                .addedByUserId(transaction.addedBy().id())
                .updatedByUserId(transaction.updatedBy().id())
                .accountId(transaction.account().id())
                .categoryId(transaction.category().id())
                .type(transaction.type())
                .amount(transaction.amount())
                .description(transaction.description())
                .transactionDate(transaction.transactionDate())
                .recurringTransactionId(transaction.recurringTransactionId())
                .createdAt(transaction.createdAt())
                .updatedAt(transaction.updatedAt())
                .build();
    }
}