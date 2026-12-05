package com.fabiankevin.app.models.recurring_transactions;

import com.fabiankevin.app.models.User;
import lombok.Builder;

@Builder(toBuilder = true)
public record RecurringTransactionSummary(
        RecurringTransaction recurringTransaction,
        User addedBy,
        User updatedBy,
        int remainingDays,
        TransactionStatus transactionStatus) {

}
