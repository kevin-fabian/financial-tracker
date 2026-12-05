package com.fabiankevin.app.persistence.entities;

import com.fabiankevin.app.accounts.persistence.entities.AccountEntity;
import com.fabiankevin.app.categories.persistence.entities.CategoryEntity;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Builder(toBuilder = true)
@Data
@AllArgsConstructor
@NoArgsConstructor
@Table(name = "recurring_transactions", indexes = {
        @Index(name = "idx_recurring_transactions_account_id", columnList = "account_id"),
        @Index(name = "idx_recurring_transactions_category_id", columnList = "category_id")
})
@Entity
public class RecurringTransactionEntity {
    @Id
    private UUID id;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "added_by")
    private UUID addedBy;

    @Column(length = 255)
    private String description;

    @Column(nullable = false)
    private double amount;

    @Column(name = "variable_amount", nullable = false)
    private boolean variableAmount;

    @ManyToOne
    @JoinColumn(name = "category_id")
    private CategoryEntity category;

    @ManyToOne
    @JoinColumn(name = "account_id")
    private AccountEntity account;

    @Column(name = "day_of_month", nullable = false)
    private int dayOfMonth;

    @Column(name = "next_occurrence_date")
    private LocalDate nextOccurrenceDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RecurringTransactionStatus status;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public static RecurringTransactionEntity from(RecurringTransaction recurringTransaction) {
        if (recurringTransaction == null) return null;
        return RecurringTransactionEntity.builder()
                .id(recurringTransaction.id())
                .updatedBy(recurringTransaction.updatedById())
                .addedBy(recurringTransaction.addedById())
                .description(recurringTransaction.description())
                .amount(recurringTransaction.amount())
                .variableAmount(recurringTransaction.variableAmount())
                .category(CategoryEntity.from(recurringTransaction.category()))
                .account(AccountEntity.from(recurringTransaction.account()))
                .dayOfMonth(recurringTransaction.dayOfMonth())
                .nextOccurrenceDate(recurringTransaction.nextOccurrenceDate())
                .endDate(recurringTransaction.endDate())
                .status(recurringTransaction.status())
                .createdAt(recurringTransaction.createdAt())
                .updatedAt(recurringTransaction.updatedAt())
                .build();
    }

    public RecurringTransaction toModel() {
        return RecurringTransaction.builder()
                .id(this.id)
                .updatedById(this.updatedBy)
                .addedById(this.addedBy)
                .description(this.description)
                .amount(this.amount)
                .variableAmount(this.variableAmount)
                .category(this.category != null ? this.category.toModel() : null)
                .account(this.account != null ? this.account.toModel() : null)
                .dayOfMonth(this.dayOfMonth)
                .nextOccurrenceDate(this.nextOccurrenceDate)
                .endDate(this.endDate)
                .status(this.status)
                .createdAt(this.createdAt)
                .updatedAt(this.updatedAt)
                .build();
    }
}
