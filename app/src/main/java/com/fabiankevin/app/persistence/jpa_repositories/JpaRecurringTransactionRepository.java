package com.fabiankevin.app.persistence.jpa_repositories;

import com.fabiankevin.app.persistence.entities.RecurringTransactionEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

public interface JpaRecurringTransactionRepository extends JpaRepository<RecurringTransactionEntity, UUID> {
    @EntityGraph(attributePaths = {"account", "category"})
    List<RecurringTransactionEntity> findAllByAccountUserId(UUID userId);

    @EntityGraph(attributePaths = {"account", "category"})
    @Query("""
            SELECT rt FROM RecurringTransactionEntity rt
            WHERE rt.nextOccurrenceDate < :now
              AND rt.variableAmount = false
              AND rt.status = 'ACTIVE'
            """)
    Stream<RecurringTransactionEntity> streamDueRecurringTransactions(@Param("now") LocalDate now);

    @EntityGraph(attributePaths = {"account", "category"})
    Optional<RecurringTransactionEntity> findByIdAndAccountUserId(UUID id, UUID userId);

    int deleteByIdAndAccountUserId(UUID id, UUID userId);

    @Modifying
    @Query("DELETE FROM RecurringTransactionEntity rt WHERE rt.account.userId = :userId")
    void deleteAllByAccountUserId(@Param("userId") UUID userId);
}
