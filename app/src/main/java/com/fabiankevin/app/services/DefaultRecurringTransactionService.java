package com.fabiankevin.app.services;

import com.fabiankevin.app.accounts.domain.exceptions.AccountNotFoundException;
import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.domain.repositories.AccountRepository;
import com.fabiankevin.app.categories.domain.exceptions.CategoryNotFoundException;
import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.domain.repositories.CategoryRepository;
import com.fabiankevin.app.clients.UserClient;
import com.fabiankevin.app.exceptions.InvalidAmountException;
import com.fabiankevin.app.exceptions.InvalidDurationException;
import com.fabiankevin.app.exceptions.NotFoundException;
import com.fabiankevin.app.models.Transaction;
import com.fabiankevin.app.models.User;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionStatus;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionSummary;
import com.fabiankevin.app.models.recurring_transactions.TransactionStatus;
import com.fabiankevin.app.persistence.RecurringTransactionRepository;
import com.fabiankevin.app.persistence.TransactionRepository;
import com.fabiankevin.app.services.recurring_transactions.commands.CreateRecurringTransactionCommand;
import com.fabiankevin.app.services.recurring_transactions.commands.UpdateRecurringTransactionCommand;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultRecurringTransactionService implements RecurringTransactionService {
    private static final int BATCH_SIZE = 50;
    private final RecurringTransactionRepository recurringTransactionRepository;
    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final UserClient userClient;
    private final HouseholdService householdService;

    @Override
    public RecurringTransactionSummary create(CreateRecurringTransactionCommand command) {
        if (command.variableAmount() && command.amount() != 0) {
            throw new InvalidAmountException("amount must be zero when variableAmount is true");
        }
        if (!command.noEndDate() && (command.dayOfMonth() < 1 || command.dayOfMonth() > 31)) {
            throw new IllegalArgumentException("dayOfMonth must be between 1 and 31");
        }

        Account account = accountRepository.findById(command.accountId())
                .orElseThrow(AccountNotFoundException::new);
        Category category = categoryRepository.findById(command.categoryId())
                .orElseThrow(CategoryNotFoundException::new);

        LocalDate today = LocalDate.now();
        LocalDate endDate = command.noEndDate() ? null : today.plusMonths(command.durationMonths());
        LocalDate nextOccurrenceDate = deriveNextOccurrenceDate(command.dayOfMonth(), today);
        Instant instantNow = Instant.now();

        RecurringTransaction recurringTransaction = RecurringTransaction.builder()
                .id(command.id() != null ? command.id() : UUID.randomUUID())
                .updatedById(command.userId())
                .addedById(command.userId())
                .description(command.description())
                .amount(command.amount())
                .variableAmount(command.variableAmount())
                .category(category)
                .account(account)
                .dayOfMonth(command.dayOfMonth())
                .nextOccurrenceDate(nextOccurrenceDate)
                .endDate(endDate)
                .status(RecurringTransactionStatus.ACTIVE)
                .createdAt(instantNow)
                .updatedAt(instantNow)
                .build();

        RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);

        User user = userClient.getUsersByIds(List.of(command.userId())).stream().findFirst().orElse(null);

        return RecurringTransactionSummary.builder()
                .recurringTransaction(saved)
                .updatedBy(user)
                .remainingDays(computeRemainingDays(saved.nextOccurrenceDate(), today))
                .transactionStatus(computeTransactionStatus(saved, today))
                .build();
    }

    @Override
    public List<RecurringTransactionSummary> getRecurringTransactionsByUserId(UUID userId) {
        LocalDate today = LocalDate.now();
        List<UUID> userIds = householdService.getHouseholdMembersUserIds(userId);
        List<RecurringTransaction> transactions = recurringTransactionRepository.findByUserIds(userIds, today);
        return enrichWithUserData(transactions, today);
    }

    private List<RecurringTransactionSummary> enrichWithUserData(List<RecurringTransaction> transactions, LocalDate today) {
        List<UUID> userIds = transactions.stream()
                .map(rt -> rt.account().user().id())
                .distinct()
                .toList();

        if (userIds.isEmpty()) {
            return transactions.stream()
                    .map(rt -> RecurringTransactionSummary.builder()
                            .recurringTransaction(rt)
                            .remainingDays(computeRemainingDays(rt.nextOccurrenceDate(), today))
                            .transactionStatus(computeTransactionStatus(rt, today))
                            .build())
                    .toList();
        }

        var usersById = userClient.getUsersByIds(userIds).stream()
                .collect(Collectors.toMap(User::id, u -> u));

        return transactions.stream()
                .map(rt -> {
                    UUID accountUserId = rt.account().user().id();
                    User user = usersById.get(accountUserId);
                    return RecurringTransactionSummary.builder()
                            .recurringTransaction(rt)
                            .updatedBy(user)
                            .remainingDays(computeRemainingDays(rt.nextOccurrenceDate(), today))
                            .transactionStatus(computeTransactionStatus(rt, today))
                            .build();
                })
                .toList();
    }

    @Transactional
    @Override
    public RecurringTransaction deleteRecurringTransactionById(UUID id, UUID userId) {
        RecurringTransaction existing = recurringTransactionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Recurring transaction not found"));

        householdService.validateHouseholdAccess(userId, existing.account().user().id());

        recurringTransactionRepository.deleteByIdAndUserId(id, userId);
        return existing;
    }

    @Transactional
    @Override
    public void deleteAllByUserId(UUID userId) {
        recurringTransactionRepository.deleteAllByUserId(userId);
    }

    @Transactional
    @Override
    public RecurringTransactionSummary updateRecurringTransaction(UpdateRecurringTransactionCommand command) {
        RecurringTransaction existing = recurringTransactionRepository.findById(command.id())
                .orElseThrow(() -> new NotFoundException("Recurring transaction not found"));

        householdService.validateHouseholdAccess(command.userId(), existing.account().user().id());

        boolean newVariableAmount = Optional.ofNullable(command.variableAmount()).orElse(existing.variableAmount());
        double newAmount = Optional.ofNullable(command.amount()).orElse(existing.amount());
        if (newVariableAmount && newAmount != 0) {
            throw new InvalidAmountException("amount must be zero when variableAmount is true");
        }

        Category category = Optional.ofNullable(command.categoryId())
                .map(id -> categoryRepository.findById(id).orElseThrow(CategoryNotFoundException::new))
                .orElse(existing.category());

        Account account = Optional.ofNullable(command.accountId())
                .map(id -> accountRepository.findById(id).orElseThrow(AccountNotFoundException::new))
                .orElse(existing.account());

        boolean noEndDate = Optional.ofNullable(command.noEndDate()).orElse(existing.endDate() == null);
        int dayOfMonth = Optional.ofNullable(command.dayOfMonth()).orElse(existing.dayOfMonth());
        int durationMonths = Optional.ofNullable(command.durationMonths()).orElse(0);

        if (!noEndDate && command.durationMonths() == null && existing.endDate() == null) {
            throw new InvalidDurationException("durationMonths is required when noEndDate is false and no existing endDate");
        }

        LocalDate today = LocalDate.now();
        LocalDate endDate;
        if (noEndDate) {
            endDate = null;
        } else if (command.durationMonths() != null) {
            endDate = today.plusMonths(durationMonths);
        } else {
            endDate = existing.endDate();
        }

        LocalDate nextOccurrenceDate = Optional.ofNullable(command.dayOfMonth())
                .map(dm -> deriveNextOccurrenceDate(dm, today))
                .orElse(existing.nextOccurrenceDate());

        RecurringTransaction updated = existing.toBuilder()
                .description(Optional.ofNullable(command.description()).orElse(existing.description()))
                .amount(newAmount)
                .variableAmount(newVariableAmount)
                .category(category)
                .account(account)
                .dayOfMonth(dayOfMonth)
                .nextOccurrenceDate(nextOccurrenceDate)
                .endDate(endDate)
                .updatedAt(Instant.now())
                .build();

        RecurringTransaction saved = recurringTransactionRepository.update(updated);

        User user = userClient.getUsersByIds(List.of(command.userId())).stream().findFirst().orElse(null);

        return RecurringTransactionSummary.builder()
                .recurringTransaction(saved)
                .updatedBy(user)
                .remainingDays(computeRemainingDays(saved.nextOccurrenceDate(), today))
                .transactionStatus(computeTransactionStatus(saved, today))
                .build();
    }

    private LocalDate deriveNextOccurrenceDate(int dayOfMonth, LocalDate today) {
        if (dayOfMonth < 1 || dayOfMonth > 31) {
            return today.plusMonths(1);
        }
        if (today.getDayOfMonth() < dayOfMonth) {
            return today.withDayOfMonth(dayOfMonth);
        }
        return today.plusMonths(1).withDayOfMonth(dayOfMonth);
    }

    @Async
    @Transactional
    @Override
    public void processDueRecurringTransactions() {
        LocalDate today = LocalDate.now();
        Instant instantNow = Instant.now();
        List<Transaction> batch = new ArrayList<>(BATCH_SIZE);
        List<RecurringTransaction> recurringBatch = new ArrayList<>(BATCH_SIZE);

        try (Stream<RecurringTransaction> stream = recurringTransactionRepository.streamDueRecurringTransactions(today)) {
            stream.forEach(recurring -> {
                log.info("Recurring txn: {}", recurring.account());
                Transaction transaction = Transaction.builder()
                        .account(recurring.account())
                        .category(recurring.category())
                        .type(recurring.category().type())
                        .amount(recurring.amount())
                        .description(recurring.description())
                        .transactionDate(today)
                        .recurringTransactionId(recurring.id())
                        .createdAt(instantNow)
                        .updatedAt(instantNow)
                        .addedBy(User.of(recurring.account().user().id()))
                        .updatedBy(User.of(recurring.account().user().id()))
                        .build();
                batch.add(transaction);

                LocalDate nextOccurrenceDate = advanceToNextOccurrence(recurring, today);
                recurringBatch.add(recurring.toBuilder()
                        .nextOccurrenceDate(nextOccurrenceDate)
                        .updatedAt(instantNow)
                        .build());

                if (batch.size() >= BATCH_SIZE) {
                    transactionRepository.saveAll(new ArrayList<>(batch));
                    recurringTransactionRepository.saveAll(new ArrayList<>(recurringBatch));
                    batch.clear();
                    recurringBatch.clear();
                    transactionRepository.flush();
                }
            });
        }

        if (!batch.isEmpty()) {
            transactionRepository.saveAll(batch);
            recurringTransactionRepository.saveAll(recurringBatch);
            transactionRepository.flush();
        }
    }

    private LocalDate advanceToNextOccurrence(RecurringTransaction recurring, LocalDate today) {
        LocalDate nextMonth = today.plusMonths(1);
        int dayOfMonth = recurring.dayOfMonth();
        if (dayOfMonth < 1 || dayOfMonth > 31) {
            return nextMonth;
        }
        return nextMonth.withDayOfMonth(Math.min(dayOfMonth, nextMonth.lengthOfMonth()));
    }

    private int computeRemainingDays(LocalDate nextOccurrenceDate, LocalDate today) {
        return (int) ChronoUnit.DAYS.between(today, nextOccurrenceDate);
    }

    private TransactionStatus computeTransactionStatus(RecurringTransaction recurring, LocalDate today) {
        if (recurring.nextOccurrenceDate() != null && !recurring.nextOccurrenceDate().isAfter(today)) {
            return TransactionStatus.PAID;
        }
        return TransactionStatus.UPCOMING;
    }

}
