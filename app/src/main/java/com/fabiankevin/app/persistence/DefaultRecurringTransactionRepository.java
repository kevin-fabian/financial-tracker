package com.fabiankevin.app.persistence;

import com.fabiankevin.app.models.recurring_transactions.RecurringTransaction;
import com.fabiankevin.app.persistence.entities.RecurringTransactionEntity;
import com.fabiankevin.app.persistence.jpa_repositories.JpaRecurringTransactionRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

@Repository
@RequiredArgsConstructor
public class DefaultRecurringTransactionRepository implements RecurringTransactionRepository {
    private final JpaRecurringTransactionRepository jpaRecurringTransactionRepository;
    private final EntityManager entityManager;

    @Transactional
    @Override
    public RecurringTransaction save(RecurringTransaction recurringTransaction) {
        if (recurringTransaction == null) {
            throw new InvalidDataAccessApiUsageException("RecurringTransaction must not be null");
        }
        RecurringTransactionEntity entity = RecurringTransactionEntity.from(recurringTransaction);
        entity.setId(Optional.ofNullable(entity.getId()).orElse(UUID.randomUUID()));
        entityManager.persist(entity);
        return entity.toModel();
    }

    @Override
    public RecurringTransaction update(RecurringTransaction recurringTransaction) {
        if (recurringTransaction == null) {
            throw new InvalidDataAccessApiUsageException("RecurringTransaction must not be null");
        }
        Optional.ofNullable(recurringTransaction.id())
                .orElseThrow(() -> new IllegalArgumentException("RecurringTransaction id must not be null for update"));
        return jpaRecurringTransactionRepository.save(RecurringTransactionEntity.from(recurringTransaction)).toModel();
    }

    @Override
    public List<RecurringTransaction> saveAll(List<RecurringTransaction> recurringTransactions) {
        List<RecurringTransactionEntity> entities = recurringTransactions.stream()
                .map(RecurringTransactionEntity::from)
                .toList();
        return jpaRecurringTransactionRepository.saveAll(entities).stream()
                .map(RecurringTransactionEntity::toModel)
                .toList();
    }

    @Override
    public List<RecurringTransaction> findByUserId(UUID userId, LocalDate now) {
        return jpaRecurringTransactionRepository.findAllByAccountUserId(userId).stream()
                .map(RecurringTransactionEntity::toModel)
                .toList();
    }

    @Override
    public List<RecurringTransaction> findByUserIds(List<UUID> userIds, LocalDate now) {
        return userIds.stream()
                .flatMap(userId -> jpaRecurringTransactionRepository.findAllByAccountUserId(userId).stream())
                .map(RecurringTransactionEntity::toModel)
                .toList();
    }

    @Override
    public Stream<RecurringTransaction> streamDueRecurringTransactions(LocalDate now) {
        return jpaRecurringTransactionRepository.streamDueRecurringTransactions(now)
                .map(RecurringTransactionEntity::toModel);
    }

    @Override
    public Optional<RecurringTransaction> findById(UUID id) {
        return jpaRecurringTransactionRepository.findById(id)
                .map(RecurringTransactionEntity::toModel);
    }

    @Override
    public int deleteByIdAndUserId(UUID id, UUID userId) {
        return jpaRecurringTransactionRepository.deleteByIdAndAccountUserId(id, userId);
    }

    @Override
    public Optional<RecurringTransaction> findByIdAndUserId(UUID id, UUID userId) {
        return jpaRecurringTransactionRepository.findByIdAndAccountUserId(id, userId)
                .map(RecurringTransactionEntity::toModel);
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        jpaRecurringTransactionRepository.deleteAllByAccountUserId(userId);
    }
}
