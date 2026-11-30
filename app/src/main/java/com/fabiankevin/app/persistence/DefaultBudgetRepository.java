package com.fabiankevin.app.persistence;

import com.fabiankevin.app.models.budgets.Budget;
import com.fabiankevin.app.models.budgets.BudgetSummary;
import com.fabiankevin.app.persistence.entities.BudgetEntity;
import com.fabiankevin.app.persistence.entities.projections.BudgetSummaryProjection;
import com.fabiankevin.app.persistence.jpa_repositories.JpaBudgetRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DefaultBudgetRepository implements BudgetRepository {
    private final JpaBudgetRepository jpaBudgetRepository;
    private final EntityManager entityManager;

    @Transactional
    @Override
    public Budget save(Budget budget) {
        if (budget == null) {
            throw new InvalidDataAccessApiUsageException("Budget must not be null");
        }
        BudgetEntity entity = BudgetEntity.from(budget);
        entity.setId(Optional.ofNullable(entity.getId()).orElse(UUID.randomUUID()));
        entityManager.persist(entity);
        return entity.toModel();
    }

    @Override
    public Budget update(Budget budget) {
        if (budget == null) {
            throw new InvalidDataAccessApiUsageException("Budget must not be null");
        }
        Optional.ofNullable(budget.id())
                .orElseThrow(() -> new IllegalArgumentException("Budget id must not be null for update"));
        return jpaBudgetRepository.save(BudgetEntity.from(budget)).toModel();
    }

    @Override
    public Optional<Budget> findById(UUID id) {
        return jpaBudgetRepository.findById(id).map(BudgetEntity::toModel);
    }

    @Override
    public Optional<Budget> findByIdAndUserId(UUID id, UUID userId) {
        return jpaBudgetRepository.findByIdAndUserId(id, userId).map(BudgetEntity::toModel);
    }

    @Override
    public boolean existsByCategoryIdAndUserId(UUID categoryId, UUID userId) {
        return jpaBudgetRepository.existsByCategoryIdAndUserId(categoryId, userId);
    }

    @Override
    public boolean existsByCategoryIdAndUserIdAndIdNot(UUID categoryId, UUID userId, UUID id) {
        return jpaBudgetRepository.existsByCategoryIdAndUserIdAndIdNot(categoryId, userId, id);
    }

    @Override
    public boolean existsByCategoryIdAndUserIdAndCreatedAtBetween(UUID categoryId, UUID userId, Instant startInclusive, Instant endExclusive) {
        return jpaBudgetRepository.existsByCategoryIdAndUserIdAndCreatedAtBetween(categoryId, userId, startInclusive, endExclusive);
    }

    @Override
    public int deleteByIdAndUserId(UUID id, UUID userId) {
        return jpaBudgetRepository.deleteByIdAndUserId(id, userId);
    }

    @Override
    public void deleteById(UUID id) {
        jpaBudgetRepository.deleteById(id);
    }

    @Override
    public List<Budget> findAllByUserIdAndCreatedAtBetween(UUID userId, Instant startInclusive, Instant endExclusive) {
        return jpaBudgetRepository.findAllByUserIdAndCreatedAtBetween(userId, startInclusive, endExclusive)
                .stream()
                .map(BudgetEntity::toModel)
                .toList();
    }

    @Override
    public List<BudgetSummary> findAllBudgetSummaryByUserId(List<UUID> usersId, LocalDate startMonth, LocalDate endMonth) {
        return jpaBudgetRepository.findAllBudgetSummaryByUserIds(usersId, startMonth, endMonth)
                .stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    public Optional<BudgetSummary> findBudgetSummaryById(UUID id) {
        LocalDate today = LocalDate.now();
        LocalDate startMonth = today.withDayOfMonth(1);
        LocalDate endMonth = today.withDayOfMonth(today.lengthOfMonth());

        return jpaBudgetRepository.findByBudgetId(id, startMonth, endMonth)
                .map(this::toSummary);
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        jpaBudgetRepository.deleteAllByUserId(userId);
    }

    private BudgetSummary toSummary(BudgetSummaryProjection projection) {
        double spent = projection.spent();
        Budget budget = projection.budget().toModel();
        double allocated = budget.allocated();
        double spentPercentage = allocated > 0 ? (spent / allocated) * 100.0 : 0.0;

        return BudgetSummary.builder()
                .budget(budget)
                .spent(spent)
                .spentPercentage(spentPercentage)
                .build();
    }
}
