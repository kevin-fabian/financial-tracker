package com.fabiankevin.app.persistence;

import com.fabiankevin.app.accounts.domain.models.Account;
import com.fabiankevin.app.accounts.domain.models.AccountType;
import com.fabiankevin.app.accounts.persistence.JpaAccountRepository;
import com.fabiankevin.app.accounts.persistence.entities.AccountEntity;
import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.persistence.JpaCategoryRepository;
import com.fabiankevin.app.categories.persistence.entities.CategoryEntity;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionStatus;
import com.fabiankevin.app.models.recurring_transactions.RecurringTransactionSummary;
import com.fabiankevin.app.models.recurring_transactions.TransactionStatus;
import com.fabiankevin.app.persistence.entities.RecurringTransactionEntity;
import com.fabiankevin.app.persistence.entities.TransactionEntity;
import com.fabiankevin.app.persistence.jpa_repositories.JpaRecurringTransactionRepository;
import com.fabiankevin.app.persistence.jpa_repositories.JpaTransactionRepository;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ActiveProfiles("test")
@DataJpaTest
@Import(DefaultRecurringTransactionRepository.class)
@Transactional
class DefaultRecurringTransactionRepositoryTest {

    @MockitoSpyBean
    private JpaRecurringTransactionRepository jpaRecurringTransactionRepository;

    @Autowired
    private JpaAccountRepository jpaAccountRepository;

    @Autowired
    private JpaCategoryRepository jpaCategoryRepository;

    @Autowired
    private JpaTransactionRepository jpaTransactionRepository;

    @Autowired
    private RecurringTransactionRepository recurringTransactionRepository;

    private RecurringTransaction recurringTransaction;

    @BeforeEach
    void setUp() {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        AccountEntity account = jpaAccountRepository.saveAndFlush(AccountEntity.builder()
                .id(UUID.randomUUID())
                .name("Checking")
                .userId(userId)
                .currency("USD")
                .type(AccountType.CASH.name())
                .createdAt(now)
                .updatedAt(now)
                .build());
        CategoryEntity category = jpaCategoryRepository.saveAndFlush(CategoryEntity.builder()
                .id(UUID.randomUUID())
                .name("GROCERIES")
                .transactionType(TransactionType.EXPENSE)
                .userId(userId)
                .icon("local_grocery_store")
                .active(true)
                .createdAt(now)
                .updatedAt(now)
                .build());

        recurringTransaction = RecurringTransaction.builder()
                .id(UUID.randomUUID())
                .updatedById(userId)
                .addedById(userId)
                .description("Monthly subscription")
                .amount(15.99)
                .category(category.toModel())
                .account(account.toModel())
                .dayOfMonth(15)
                .nextOccurrenceDate(LocalDate.of(2026, 8, 15))
                .endDate(null)
                .status(RecurringTransactionStatus.ACTIVE)
                .createdAt(now)
                .updatedAt(now)
                .build();

        Mockito.reset(jpaRecurringTransactionRepository);
    }

    @Nested
    class Save {
        @Test
        void givenValidRecurringTransaction_persistsAndRetrievesAllFields() {
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);

            assertNotNull(saved.id(), "recurring transaction id should have been generated");
            assertEquals(recurringTransaction.description(), saved.description(), "description should match");
            assertEquals(recurringTransaction.amount(), saved.amount(), "amount should match");
            assertEquals(recurringTransaction.dayOfMonth(), saved.dayOfMonth(), "dayOfMonth should match");
            assertEquals(recurringTransaction.status(), saved.status(), "status should match");
            assertEquals(recurringTransaction.category().id(), saved.category().id(), "category should match");
            assertEquals(recurringTransaction.account().id(), saved.account().id(), "account should match");
            assertEquals(recurringTransaction.nextOccurrenceDate(), saved.nextOccurrenceDate(), "nextOccurrenceDate should match");
            assertEquals(recurringTransaction.endDate(), saved.endDate(), "endDate should match");
            assertNotNull(saved.createdAt(), "createdAt should not be null");
            assertNotNull(saved.updatedAt(), "updatedAt should not be null");
        }

        @Test
        void givenNull_shouldThrowInvalidDataAccessApiUsageException() {
            Assertions.assertThatThrownBy(() -> recurringTransactionRepository.save(null))
                    .as("saving null should throw InvalidDataAccessApiUsageException")
                    .isInstanceOf(InvalidDataAccessApiUsageException.class);
        }
    }

    @Nested
    class Update {
        @Test
        void givenExistingRecurringTransaction_shouldUpdateAndReturn() {
            RecurringTransactionEntity savedEntity = jpaRecurringTransactionRepository.save(RecurringTransactionEntity.builder()
                    .id(recurringTransaction.id())
                    .updatedBy(recurringTransaction.updatedById())
                    .description("Monthly subscription")
                    .amount(15.99)
                    .dayOfMonth(15)
                    .nextOccurrenceDate(LocalDate.of(2026, 8, 15))
                    .endDate(null)
                    .status(RecurringTransactionStatus.ACTIVE)
                    .category(jpaCategoryRepository.findAll().getFirst())
                    .account(jpaAccountRepository.findAll().getFirst())
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build());

            RecurringTransaction updated = RecurringTransaction.builder()
                    .id(savedEntity.getId())
                    .updatedById(savedEntity.getUpdatedBy())
                    .addedById(savedEntity.getAddedBy())
                    .description("Updated subscription")
                    .amount(25.99)
                    .category(savedEntity.getCategory().toModel())
                    .account(savedEntity.getAccount().toModel())
                    .dayOfMonth(20)
                    .nextOccurrenceDate(savedEntity.getNextOccurrenceDate())
                    .endDate(savedEntity.getEndDate())
                    .status(RecurringTransactionStatus.ACTIVE)
                    .createdAt(savedEntity.getCreatedAt())
                    .updatedAt(Instant.now())
                    .build();

            RecurringTransaction result = recurringTransactionRepository.update(updated);

            assertEquals(result.id(), savedEntity.getId(), "id should be preserved");
            assertEquals("Updated subscription", result.description(), "description should be updated");
            assertEquals(25.99, result.amount(), "amount should be updated");
            assertEquals(20, result.dayOfMonth(), "dayOfMonth should be updated");
        }

        @Test
        void givenNull_shouldThrowInvalidDataAccessApiUsageException() {
            Assertions.assertThatThrownBy(() -> recurringTransactionRepository.update(null))
                    .as("updating null should throw InvalidDataAccessApiUsageException")
                    .isInstanceOf(InvalidDataAccessApiUsageException.class);
        }
    }

    @Nested
    class FindSummaries {

        @Test
        void givenUserIdWithPaidRecurringTransaction_thenReturnsSummaryWithPaidStatus() {
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);
            UUID userId = saved.updatedById();
            Instant now = Instant.now();

            Account account = saved.account();
            Category category = saved.category();

            jpaTransactionRepository.saveAndFlush(TransactionEntity.builder()
                    .id(UUID.randomUUID())
                    .account(AccountEntity.builder().id(account.id()).name(account.name()).userId(account.user().id())
                            .currency(account.currency().getCurrencyCode()).type(account.type().name())
                            .active(account.active()).createdAt(now).updatedAt(now).build())
                    .category(CategoryEntity.builder().id(category.id()).name(category.name())
                            .transactionType(category.type()).userId(category.userId()).icon(category.icon())
                            .active(category.active()).createdAt(now).updatedAt(now).build())
                    .amount(15.99)
                    .description("Monthly subscription")
                    .transactionDate(LocalDate.of(2026, 1, 15))
                    .recurringTransactionId(saved.id())
                    .createdAt(now)
                    .updatedAt(now)
                    .build());

            LocalDate referenceNow = LocalDate.of(2026, 9, 1);

            List<RecurringTransactionSummary> summaries = recurringTransactionRepository.findSummariesByUserId(userId, referenceNow);

            Assertions.assertThat(summaries).hasSize(1);
            RecurringTransactionSummary summary = summaries.getFirst();
            assertEquals(0, summary.remainingDays(), "remainingDays initial value should be zero");
            assertEquals(saved.id(), summary.id(), "summary id should match saved recurring transaction id");
            assertEquals("Monthly subscription", summary.description(), "description should match");
            assertEquals(15.99, summary.amount(), "amount should match");
            assertEquals(15, summary.dayOfMonth(), "dayOfMonth should match");
            assertEquals(TransactionStatus.PAID, summary.transactionStatus(), "status should be PAID when transaction exists and nextOccurrenceDate is in the past");
            assertEquals(RecurringTransactionStatus.ACTIVE, summary.status(), "recurring transaction status should match");
            assertEquals(saved.nextOccurrenceDate(), summary.nextOccurrenceDate(), "nextOccurrenceDate should match");
            assertEquals(saved.endDate(), summary.endDate(), "endDate should match");
            assertNotNull(summary.category(), "category should not be null");
            assertEquals(category.id(), summary.category().id(), "category id should match");
            assertNotNull(summary.account(), "account should not be null");
            assertEquals(account.id(), summary.account().id(), "account id should match");

            verify(jpaRecurringTransactionRepository, times(1)).findAllSummariesByUserId(userId, referenceNow);
        }

        @Test
        void givenOverdueRecurringTransactionWithNoLinkedTransaction_thenReturnsSummaryWithOverdueStatus() {
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);
            UUID userId = saved.updatedById();

            LocalDate referenceNow = LocalDate.of(2026, 9, 1);

            List<RecurringTransactionSummary> summaries = recurringTransactionRepository.findSummariesByUserId(userId, referenceNow);

            Assertions.assertThat(summaries).hasSize(1);
            assertEquals(TransactionStatus.OVERDUE, summaries.getFirst().transactionStatus(),
                    "status should be OVERDUE when no linked transaction exists and nextOccurrenceDate is in the past");

            verify(jpaRecurringTransactionRepository, times(1)).findAllSummariesByUserId(userId, referenceNow);
        }

        @Test
        void givenUpcomingRecurringTransaction_thenReturnsSummaryWithUpcomingStatus() {
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);
            UUID userId = saved.updatedById();

            LocalDate referenceNow = LocalDate.of(2026, 8, 1);

            List<RecurringTransactionSummary> summaries = recurringTransactionRepository.findSummariesByUserId(userId, referenceNow);

            Assertions.assertThat(summaries).hasSize(1);
            assertEquals(TransactionStatus.UPCOMING, summaries.getFirst().transactionStatus(),
                    "status should be UPCOMING when nextOccurrenceDate is in the future");

            verify(jpaRecurringTransactionRepository, times(1)).findAllSummariesByUserId(userId, referenceNow);
        }

        @Test
        void givenRecurringTransactionOwnedByOtherUser_thenReturnsEmptyList() {
            recurringTransactionRepository.save(recurringTransaction);
            UUID otherUserId = UUID.randomUUID();

            List<RecurringTransactionSummary> summaries = recurringTransactionRepository.findSummariesByUserId(otherUserId, LocalDate.now());

            Assertions.assertThat(summaries).isEmpty();

            verify(jpaRecurringTransactionRepository, times(1)).findAllSummariesByUserId(eq(otherUserId), any());
        }

        @Test
        void givenUserIdWithNoRecurringTransactions_thenReturnsEmptyList() {
            UUID userId = UUID.randomUUID();

            List<RecurringTransactionSummary> summaries = recurringTransactionRepository.findSummariesByUserId(userId, LocalDate.now());

            Assertions.assertThat(summaries).isEmpty();

            verify(jpaRecurringTransactionRepository, times(1)).findAllSummariesByUserId(eq(userId), any());
        }
    }

    @Nested
    class StreamDueRecurringTransactions {
        @Test
        void givenActiveRecurringTransactionsDueBeforeReferenceDate_thenReturnsStream() {
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);

            LocalDate referenceNow = LocalDate.of(2026, 9, 1);

            Stream<RecurringTransaction> stream = recurringTransactionRepository.streamDueRecurringTransactions(referenceNow);

            Assertions.assertThat(stream).isNotNull();
            List<RecurringTransaction> due = stream.toList();
            Assertions.assertThat(due).hasSize(1);
            assertEquals(saved.id(), due.getFirst().id(), "stream should contain the due recurring transaction");
        }

        @Test
        void givenNoRecurringTransactionsDueBeforeReferenceDate_thenReturnsEmptyStream() {
            recurringTransactionRepository.save(recurringTransaction);

            LocalDate referenceNow = LocalDate.of(2026, 8, 1);

            Stream<RecurringTransaction> stream = recurringTransactionRepository.streamDueRecurringTransactions(referenceNow);

            Assertions.assertThat(stream).isNotNull();
            List<RecurringTransaction> due = stream.toList();
            Assertions.assertThat(due).isEmpty();
        }
    }

    @Nested
    class DeleteByIdAndUserId {
        @Test
        void givenValidIdAndUserId_thenDeletesAndReturnsCount() {
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);
            UUID id = saved.id();
            UUID userId = saved.updatedById();

            int deleted = recurringTransactionRepository.deleteByIdAndUserId(id, userId);

            assertEquals(1, deleted, "should have deleted 1 recurring transaction");
            Assertions.assertThat(recurringTransactionRepository.findByIdAndUserId(id, userId)).isEmpty();
        }

        @Test
        void givenNonExistentId_thenDeletesNothingAndReturnsZero() {
            recurringTransactionRepository.save(recurringTransaction);
            UUID nonExistentId = UUID.randomUUID();
            UUID userId = recurringTransaction.updatedById();

            int deleted = recurringTransactionRepository.deleteByIdAndUserId(nonExistentId, userId);

            assertEquals(0, deleted, "should have deleted 0 recurring transactions");
        }
    }

    @Nested
    class FindByIdAndUserId {
        @Test
        void givenExistingIdAndUserId_thenReturnsOptionalWithTransaction() {
            RecurringTransaction saved = recurringTransactionRepository.save(recurringTransaction);
            UUID id = saved.id();
            UUID userId = saved.updatedById();

            Optional<RecurringTransaction> found = recurringTransactionRepository.findByIdAndUserId(id, userId);

            Assertions.assertThat(found).isPresent();
            assertEquals(saved.id(), found.get().id(), "found recurring transaction id should match");
            assertEquals(saved.description(), found.get().description(), "description should match");
            assertEquals(saved.amount(), found.get().amount(), "amount should match");
        }

        @Test
        void givenNonExistentId_thenReturnsEmptyOptional() {
            recurringTransactionRepository.save(recurringTransaction);
            UUID nonExistentId = UUID.randomUUID();
            UUID userId = recurringTransaction.updatedById();

            Optional<RecurringTransaction> found = recurringTransactionRepository.findByIdAndUserId(nonExistentId, userId);

            Assertions.assertThat(found).isEmpty();
        }
    }

    @Nested
    class DeleteAllByUserId {
        @Test
        void givenUserIdWithRecurringTransactions_thenDeletesAll() {
            UUID userId = UUID.randomUUID();
            UUID testRecurringId = UUID.randomUUID();
            Instant now = Instant.now();

            AccountEntity testAccount = jpaAccountRepository.saveAndFlush(AccountEntity.builder()
                    .id(UUID.randomUUID())
                    .name("Test Checking")
                    .userId(userId)
                    .currency("USD")
                    .type(AccountType.CASH.name())
                    .createdAt(now)
                    .updatedAt(now)
                    .build());
            CategoryEntity testCategory = jpaCategoryRepository.saveAndFlush(CategoryEntity.builder()
                    .id(UUID.randomUUID())
                    .name("TEST_CATEGORY")
                    .transactionType(TransactionType.EXPENSE)
                    .userId(userId)
                    .icon("test")
                    .active(true)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());
            jpaRecurringTransactionRepository.saveAndFlush(RecurringTransactionEntity.builder()
                    .id(UUID.randomUUID())
                    .updatedBy(userId)
                    .description("Test recurring")
                    .amount(10.0)
                    .dayOfMonth(1)
                    .nextOccurrenceDate(LocalDate.now())
                    .endDate(null)
                    .status(RecurringTransactionStatus.ACTIVE)
                    .category(testCategory)
                    .account(testAccount)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());

            recurringTransactionRepository.deleteAllByUserId(userId);

            Assertions.assertThat(jpaRecurringTransactionRepository.findById(testRecurringId))
                    .as("all recurring transactions should be deleted for the user")
                    .isEmpty();

            verify(jpaRecurringTransactionRepository, times(1)).deleteAllByAccountUserId(userId);
        }

        @Test
        void givenUserIdWithNoRecurringTransactions_thenDeletesSuccessfully() {
            UUID userId = UUID.randomUUID();

            recurringTransactionRepository.deleteAllByUserId(userId);

            verify(jpaRecurringTransactionRepository, times(1)).deleteAllByAccountUserId(userId);
        }

        @Test
        void givenRecurringTransactionOwnedByDifferentUser_thenNotDeleted() {
            recurringTransactionRepository.save(recurringTransaction);
            UUID targetUserId = recurringTransaction.updatedById();
            UUID otherUserId = UUID.randomUUID();

            AccountEntity otherAccount = jpaAccountRepository.saveAndFlush(AccountEntity.builder()
                    .id(UUID.randomUUID())
                    .name("Other Checking")
                    .userId(otherUserId)
                    .currency("USD")
                    .type(AccountType.CASH.name())
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build());
            CategoryEntity otherCategory = jpaCategoryRepository.saveAndFlush(CategoryEntity.builder()
                    .id(UUID.randomUUID())
                    .name("OTHER_CATEGORY")
                    .transactionType(TransactionType.INCOME)
                    .userId(otherUserId)
                    .icon("other")
                    .active(true)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build());

            RecurringTransaction otherRecurring = RecurringTransaction.builder()
                    .id(UUID.randomUUID())
                    .updatedById(otherUserId)
                    .addedById(otherUserId)
                    .description("Other user subscription")
                    .amount(29.99)
                    .category(otherCategory.toModel())
                    .account(otherAccount.toModel())
                    .dayOfMonth(20)
                    .nextOccurrenceDate(LocalDate.of(2026, 9, 20))
                    .endDate(null)
                    .status(RecurringTransactionStatus.ACTIVE)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            RecurringTransaction savedOther = recurringTransactionRepository.save(otherRecurring);

            recurringTransactionRepository.deleteAllByUserId(targetUserId);
            jpaRecurringTransactionRepository.flush();

            Optional<RecurringTransaction> found = recurringTransactionRepository.findByIdAndUserId(
                    savedOther.id(), otherUserId);
            Assertions.assertThat(found)
                    .as("recurring transactions owned by other users should not be deleted")
                    .isPresent();
            assertEquals(savedOther.description(), found.get().description(), "description should match");
        }
    }
}
