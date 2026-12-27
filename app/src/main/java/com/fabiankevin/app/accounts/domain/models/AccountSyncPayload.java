package com.fabiankevin.app.accounts.domain.models;

import lombok.Builder;

import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

@Builder
public record AccountSyncPayload(
        UUID id,
        UUID userId,
        String name,
        Currency currency,
        AccountType type,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static AccountSyncPayload from(Account account) {
        return AccountSyncPayload.builder()
                .id(account.id())
                .userId(account.user().id())
                .name(account.name())
                .currency(account.currency())
                .type(account.type())
                .active(account.active())
                .createdAt(account.createdAt())
                .updatedAt(account.updatedAt())
                .build();
    }
}