package com.fabiankevin.app.web.controllers.dtos;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.web.dtos.AccountResponse;
import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.web.dtos.CategoryResponse;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionStatus;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionSummary;
import com.fabiankevin.app.models.recurring_transactions.TransactionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Builder(toBuilder = true)
@Schema(description = "Response containing the created recurring transaction summary")
public record RecurringSummaryResponse(
        @Schema(description = "Unique identifier of the recurring transaction", example = "d290f1ee-6c54-4b01-90e6-d701748f0851")
        UUID id,

        @Schema(description = "Description", example = "Monthly subscription")
        String description,

        @Schema(description = "Amount", example = "15.99")
        double amount,

        @Schema(description = "Whether the amount varies each cycle", example = "false")
        boolean variableAmount,

        @Schema(description = "Category details",
                exampleClasses = CategoryResponse.class)
        CategoryResponse category,

        @Schema(description = "Account details",
                exampleClasses = AccountResponse.class)
        AccountResponse account,

        @Schema(description = "Day of month", example = "15")
        int dayOfMonth,

        @Schema(description = "Next occurrence date")
        LocalDate nextOccurrenceDate,

        @Schema(description = "End date (null when noEndDate is true)")
        LocalDate endDate,

        @Schema(description = "Recurring transaction status", example = "ACTIVE")
        RecurringTransactionStatus status,

        @Schema(description = "Days until next occurrence", example = "10")
        int remainingDays,

        @Schema(description = "Transaction status derived from occurrence date", example = "UPCOMING")
        TransactionStatus transactionStatus,

        @Schema(description = "User who updated the recurring transaction",
                exampleClasses = UserResponse.class)
        UserResponse updatedBy,

        @Schema(description = "Creation timestamp", example = "2025-01-01T00:00:00Z")
        Instant createdAt,

        @Schema(description = "Last update timestamp", example = "2025-06-15T10:30:00Z")
        Instant updatedAt
) {
    public static RecurringSummaryResponse from(RecurringTransactionSummary summary) {
        RecurringTransaction rt = summary.recurringTransaction();
        Category category = rt.category();
        Account account = rt.account();
        User updatedBy = summary.updatedBy();
        return RecurringSummaryResponse.builder()
                .id(rt.id())
                .description(rt.description())
                .amount(rt.amount())
                .variableAmount(rt.variableAmount())
                .category(category != null ? CategoryResponse.from(category) : null)
                .account(account != null ? AccountResponse.from(account, updatedBy) : null)
                .dayOfMonth(rt.dayOfMonth())
                .nextOccurrenceDate(rt.nextOccurrenceDate())
                .endDate(rt.endDate())
                .status(rt.status())
                .remainingDays(summary.remainingDays())
                .transactionStatus(summary.transactionStatus())
                .updatedBy(UserResponse.from(updatedBy))
                .createdAt(rt.createdAt())
                .updatedAt(rt.updatedAt())
                .build();
    }
}
