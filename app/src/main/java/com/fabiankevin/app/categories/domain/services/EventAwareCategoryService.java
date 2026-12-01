package com.fabiankevin.app.categories.domain.services;

import com.fabiankevin.app.categories.domain.models.Category;
import com.fabiankevin.app.categories.domain.models.CategorySummary;
import com.fabiankevin.app.events.EventPublisher;
import com.fabiankevin.app.events.dtos.CategoryEventPayload;
import com.fabiankevin.app.models.Page;
import com.fabiankevin.app.models.enums.EventAction;
import com.fabiankevin.app.models.enums.TransactionType;
import com.fabiankevin.app.persistence.HouseholdRepository;
import com.fabiankevin.app.services.commands.CreateCategoryCommand;
import com.fabiankevin.app.services.commands.PatchCategoryCommand;
import com.fabiankevin.app.services.queries.PageQuery;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class EventAwareCategoryService implements CategoryService {
    private final CategoryService delegate;
    private final EventPublisher categoryEventPublisher;
    private final HouseholdRepository householdRepository;

    public EventAwareCategoryService(
            @Qualifier("syncChangeAwareCategoryService")
            CategoryService delegate,
            EventPublisher categoryEventPublisher,
            HouseholdRepository householdRepository) {
        this.delegate = delegate;
        this.categoryEventPublisher = categoryEventPublisher;
        this.householdRepository = householdRepository;
    }

    @Override
    public void createCategories(List<CreateCategoryCommand> commands, UUID userId) {
        delegate.createCategories(commands, userId);
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        delegate.deleteAllByUserId(userId);
    }

    @Override
    public void disableCategory(UUID id, UUID userId) {
        delegate.disableCategory(id, userId);
    }

    @Override
    @Transactional
    public Category createCategory(CreateCategoryCommand command) {
        Category result = delegate.createCategory(command);
        CategorySummary summary = getCategorySummary(result);
        publishEvent(summary, EventAction.CATEGORY_ADDED, command.userId());
        return result;
    }

    @Override
    public CategorySummary getCategoryById(UUID id, UUID userId) {
        return delegate.getCategoryById(id, userId);
    }

    @Override
    public Page<Category> getCategoriesByPageQuery(PageQuery query, UUID userId, TransactionType type) {
        return delegate.getCategoriesByPageQuery(query, userId, type);
    }

    @Override
    public Page<CategorySummary> getCategorySummariesByPageQuery(PageQuery query, UUID userId, TransactionType type) {
        return delegate.getCategorySummariesByPageQuery(query, userId, type);
    }

    @Override
    @Transactional
    public CategorySummary patchCategory(PatchCategoryCommand command) {
        CategorySummary result = delegate.patchCategory(command);
        publishEvent(result, EventAction.CATEGORY_UPDATED, command.userId());
        return result;
    }

    @Override
    @Transactional
    public void deleteCategoryById(UUID id, UUID userId) {
        CategorySummary existing = delegate.getCategoryById(id, userId);
        delegate.deleteCategoryById(id, userId);
        publishEvent(existing, EventAction.CATEGORY_DELETED, userId);
    }

    private CategorySummary getCategorySummary(Category category) {
        return CategorySummary.builder()
                .category(category)
                .totalAmount(0.0)
                .percentage(0.0)
                .totalTransactions(0)
                .build();
    }

    private void publishEvent(CategorySummary summary, EventAction action, UUID userId) {
        householdRepository.findByUserId(userId).ifPresent(household ->
                categoryEventPublisher.publish(household.id(), new CategoryEventPayload(
                        action,
                        userId.toString(),
                        summary
                ))
        );
    }
}
